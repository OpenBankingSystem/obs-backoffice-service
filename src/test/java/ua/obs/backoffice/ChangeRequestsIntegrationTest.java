package ua.obs.backoffice;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ua.obs.access.api.v1.AccessMembership;
import ua.obs.access.api.v1.GrantMembershipRequest;
import ua.obs.access.api.v1.ListMembershipsResponse;
import ua.obs.access.api.v1.MembershipStatus;
import ua.obs.backoffice.application.change.ChangeKind;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.grpc.gateway.AccountManagement;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateRoleManagementGateway;
import ua.obs.backoffice.infrastructure.grpc.gateway.MembershipManagementGateway;
import ua.obs.backoffice.infrastructure.grpc.gateway.OnboardingGateway;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.web.CompanyMembershipController;
import ua.obs.backoffice.web.model.MembershipPolicy;
import ua.obs.backoffice.web.model.PersonalData;
import ua.obs.backoffice.web.request.MembershipGrantRequest;
import ua.obs.backoffice.web.request.MembershipReplacementRequest;
import ua.obs.backoffice.web.request.OnboardingBeginRequest;
import ua.obs.backoffice.web.response.ChangeRequestResponse;

/** One employee must not be able to take over a customer company. The database is real, the owning services are not. */
@SpringBootTest
class ChangeRequestsIntegrationTest {
    static final String COMPANY = "019d0100-0000-7000-8000-000000000001";
    static final String USER = "01900000-0000-7000-8000-000000000001";
    static final String OWNER = "01900000-0000-7000-8000-000000000002";
    static final String PROFILE = "01900000-0000-7000-8000-000000000003";
    static final UUID MAKER = UUID.randomUUID(), CHECKER = UUID.randomUUID(), THIRD = UUID.randomUUID();
    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18-alpine");
    static { DB.start(); }

    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DB::getJdbcUrl);
        properties.add("spring.datasource.username", DB::getUsername);
        properties.add("spring.datasource.password", DB::getPassword);
        properties.add("management.otlp.metrics.export.enabled", () -> false);
        properties.add("management.tracing.export.otlp.enabled", () -> false);
    }

    @MockitoBean MembershipManagementGateway memberships;
    @MockitoBean CorporateRoleManagementGateway roles;
    @MockitoBean AccountManagement accounts;
    @MockitoBean OnboardingGateway onboarding;
    @MockitoBean ua.obs.backoffice.infrastructure.grpc.gateway.SignatureMatrixGateway matrices;
    @MockitoBean BusinessGrpcClients clients;
    @Autowired ChangeRequests changes;
    @Autowired CompanyMembershipController controller;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void prepare() {
        jdbc.execute("TRUNCATE backoffice.change_requests, backoffice.audit_log");
        when(memberships.grant(anyString(), any(), anyString())).thenReturn(AccessMembership.newBuilder().setProfileId(PROFILE).build());
        when(memberships.list(anyString(), anyString(), anyInt(), anyString())).thenReturn(ListMembershipsResponse.newBuilder()
                .addMemberships(member(OWNER, "OWNER", MembershipStatus.MEMBERSHIP_STATUS_ACTIVE))
                .addMemberships(member(USER, "VIEWER", MembershipStatus.MEMBERSHIP_STATUS_ACTIVE))
                .addMemberships(member(UUID.randomUUID().toString(), "OWNER", MembershipStatus.MEMBERSHIP_STATUS_BLOCKED)).build());
        actAs(MAKER, "ADMIN");
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @AfterAll static void stop() { DB.stop(); }

    @Test void grantStaysInactiveUntilADifferentEmployeeApprovesIt() {
        var response = controller.grant(COMPANY, "grant-1", grant());
        assertThat(response.getStatusCode().value()).isEqualTo(202);
        UUID id = response.getBody().changeRequestId();
        assertThat(response.getBody().state()).isEqualTo("PENDING");
        problem(403, "SECOND_EMPLOYEE_REQUIRED", () -> changes.approve(id));
        actAs(MAKER, "SUPER_ADMIN");
        problem(403, "SECOND_EMPLOYEE_REQUIRED", () -> changes.approve(id));
        for (String role : List.of("SECURITY", "REGULATOR", "MANAGER")) {
            actAs(CHECKER, role);
            assertThatThrownBy(() -> changes.approve(id)).isInstanceOf(AccessDeniedException.class);
        }
        verify(memberships, never()).grant(anyString(), any(), anyString());

        actAs(CHECKER, "ADMIN");
        assertThat(changes.get(id).payload().get("policy").get("roles").get(0).asString()).isEqualTo("OWNER");
        var approved = changes.approve(id);
        assertThat(approved.state()).isEqualTo("EXECUTED");
        assertThat(approved.resultReference()).isEqualTo(PROFILE);
        var request = org.mockito.ArgumentCaptor.forClass(GrantMembershipRequest.class);
        verify(memberships).grant(eq(COMPANY), request.capture(), eq("change:" + id));
        assertThat(request.getValue().getUserId()).isEqualTo(USER);
        assertThat(request.getValue().getPolicy().getRolesList()).containsExactly("OWNER");
        // Only the active owner is told, once; the submitted personal data is gone.
        verify(clients, times(1)).invoke(eq("notification"), any());
        assertThat(jdbc.queryForObject("SELECT payload FROM backoffice.change_requests", String.class)).isNull();
        assertThat(changes.approve(id).state()).isEqualTo("EXECUTED");
        verify(memberships, times(1)).grant(anyString(), any(), anyString());
        assertThat(jdbc.queryForList("SELECT action FROM backoffice.audit_log ORDER BY occurred_at, event_id", String.class))
                .contains("CHANGE_REQUESTED", "CHANGE_APPROVED", "CHANGE_EXECUTED");
    }

    @Test void databaseItselfRefusesAnApprovalByTheRequester() {
        UUID id = submit("db-1").changeRequestId();
        assertThatThrownBy(() -> jdbc.update("UPDATE backoffice.change_requests SET state = 'EXECUTING', decided_by = requested_by, decided_at = now() WHERE id = ?", id))
                .hasMessageContaining("change_requests_two_employees");
    }

    @Test void blockingIsImmediateButRestoringOrChangingRightsWaits() {
        var body = new MembershipReplacementRequest(4L, "MEMBERSHIP_STATUS_BLOCKED", policy("VIEWER"));
        when(memberships.replace(anyString(), anyString(), any(), anyString())).thenReturn(member(USER, "VIEWER", MembershipStatus.MEMBERSHIP_STATUS_BLOCKED));
        when(memberships.onlyWithdrawsAccess(eq(COMPANY), eq(PROFILE), any())).thenReturn(true);
        assertThat(controller.replace(COMPANY, PROFILE, "block", body).getStatusCode().value()).isEqualTo(200);
        when(memberships.onlyWithdrawsAccess(eq(COMPANY), eq(PROFILE), any())).thenReturn(false);
        var restore = new MembershipReplacementRequest(5L, "MEMBERSHIP_STATUS_ACTIVE", policy("OWNER"));
        assertThat(controller.replace(COMPANY, PROFILE, "restore", restore).getStatusCode().value()).isEqualTo(202);
        verify(memberships, times(1)).replace(anyString(), anyString(), any(), anyString());
    }

    @Test void onlyAnUnchangedPolicyAtTheCurrentRevisionCountsAsWithdrawal() {
        var current = member(USER, "VIEWER", MembershipStatus.MEMBERSHIP_STATUS_ACTIVE).toBuilder().setRevision(4).build();
        var gateway = mock(MembershipManagementGateway.class);
        when(gateway.get(COMPANY, PROFILE)).thenReturn(current);
        when(gateway.onlyWithdrawsAccess(anyString(), anyString(), any())).thenCallRealMethod();
        var block = ua.obs.access.api.v1.ReplaceMembershipRequest.newBuilder().setExpectedRevision(4)
                .setStatus(MembershipStatus.MEMBERSHIP_STATUS_BLOCKED).setPolicy(current.getPolicy()).build();
        assertThat(gateway.onlyWithdrawsAccess(COMPANY, PROFILE, block)).isTrue();
        assertThat(gateway.onlyWithdrawsAccess(COMPANY, PROFILE, block.toBuilder().setStatus(MembershipStatus.MEMBERSHIP_STATUS_ACTIVE).build())).isFalse();
        assertThat(gateway.onlyWithdrawsAccess(COMPANY, PROFILE, block.toBuilder().setExpectedRevision(3).build())).isFalse();
        assertThat(gateway.onlyWithdrawsAccess(COMPANY, PROFILE, block.toBuilder().setPolicy(
                ua.obs.access.api.v1.MembershipPolicy.newBuilder().addRoles("OWNER")).build())).isFalse();
    }

    @Test void repeatedSubmissionIsOneRequestAndAChangedOneIsRefused() {
        assertThat(submit("same").changeRequestId()).isEqualTo(submit("same").changeRequestId());
        problem(409, "IDEMPOTENCY_CONFLICT", () -> changes.submit(ChangeKind.MEMBERSHIP_GRANT, COMPANY, null,
                new MembershipGrantRequest(USER, policy("VIEWER")), "same"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM backoffice.change_requests", Integer.class)).isEqualTo(1);
    }

    @Test void unknownOutcomeIsRepeatedOnlyByTheSameApproverWithTheSameKey() {
        UUID id = submit("retry").changeRequestId();
        actAs(CHECKER, "ADMIN");
        when(memberships.grant(anyString(), any(), anyString())).thenThrow(new BackofficeProblem(504, "UPSTREAM_TIMEOUT"))
                .thenReturn(AccessMembership.newBuilder().setProfileId(PROFILE).build());
        problem(504, "UPSTREAM_TIMEOUT", () -> changes.approve(id));
        assertThat(changes.get(id).state()).isEqualTo("EXECUTING");
        actAs(THIRD, "ADMIN");
        problem(409, "CHANGE_ALREADY_DECIDED", () -> changes.approve(id));
        problem(409, "CHANGE_ALREADY_DECIDED", () -> changes.reject(id));
        actAs(CHECKER, "ADMIN");
        assertThat(changes.approve(id).state()).isEqualTo("EXECUTED");
        verify(memberships, times(2)).grant(eq(COMPANY), any(), eq("change:" + id));
    }

    @Test void signatureMatrixIsResetOnlyAfterASecondEmployeeAndItsOwnersAreTold() {
        when(matrices.reset(anyString(), org.mockito.ArgumentMatchers.anyLong(), anyString()))
                .thenReturn(ua.obs.signature.admin.v1.MatrixStatus.newBuilder().setClientId(COMPANY).setRevision(5).build());
        var body = new ua.obs.backoffice.web.request.SignatureMatrixResetRequest(4, "Директор звільнився");
        UUID id = changes.submit(ua.obs.backoffice.application.change.ChangeKind.SIGNATURE_MATRIX_RESET, COMPANY, null, body, "reset").changeRequestId();
        problem(403, "SECOND_EMPLOYEE_REQUIRED", () -> changes.approve(id));
        verify(matrices, never()).reset(anyString(), org.mockito.ArgumentMatchers.anyLong(), anyString());
        actAs(CHECKER, "ADMIN");
        assertThat(changes.get(id).payload().get("reason").asString()).isEqualTo("Директор звільнився");
        assertThat(changes.approve(id).state()).isEqualTo("EXECUTED");
        verify(matrices).reset(COMPANY, 4, "change:" + id);
        verify(clients, times(1)).invoke(eq("notification"), any());
        problem(400, "INVALID_REVISION", () -> changes.submit(ua.obs.backoffice.application.change.ChangeKind.SIGNATURE_MATRIX_RESET, COMPANY, null,
                new ua.obs.backoffice.web.request.SignatureMatrixResetRequest(0, "x"), "reset-0"));
    }

    @Test void definiteRefusalClosesTheRequest() {
        UUID id = submit("stale").changeRequestId();
        actAs(CHECKER, "ADMIN");
        when(memberships.grant(anyString(), any(), anyString())).thenThrow(new BackofficeProblem(409, "UPSTREAM_CONFLICT"));
        problem(409, "UPSTREAM_CONFLICT", () -> changes.approve(id));
        assertThat(changes.get(id).state()).isEqualTo("FAILED");
        assertThat(changes.get(id).outcomeCode()).isEqualTo("UPSTREAM_CONFLICT");
        problem(409, "CHANGE_ALREADY_DECIDED", () -> changes.approve(id));
    }

    @Test void concurrentApprovalsApplyTheChangeOnce() throws Exception {
        UUID id = submit("race").changeRequestId();
        when(memberships.grant(anyString(), any(), anyString())).thenAnswer(call -> {
            Thread.sleep(300);
            return AccessMembership.newBuilder().setProfileId(PROFILE).build();
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var attempts = new java.util.ArrayList<Callable<Boolean>>();
            for (UUID employee : List.of(CHECKER, THIRD, CHECKER, THIRD)) attempts.add(() -> {
                actAs(employee, "ADMIN");
                try { changes.approve(id); return true; }
                catch (BackofficeProblem refused) { return false; }
            });
            assertThat(executor.invokeAll(attempts).stream().filter(result -> result.resultNow()).count()).isGreaterThanOrEqualTo(1);
        }
        verify(memberships, times(1)).grant(anyString(), any(), anyString());
    }

    @Test void rejectedWithdrawnAndExpiredRequestsNeverRunAndLoseTheirPayload() {
        UUID rejected = submit("rejected").changeRequestId(), withdrawn = submit("withdrawn").changeRequestId(), expired = submit("expired").changeRequestId();
        assertThat(changes.reject(withdrawn).state()).isEqualTo("REJECTED");
        jdbc.update("UPDATE backoffice.change_requests SET expires_at = now() - interval '1 second' WHERE id = ?", expired);
        actAs(CHECKER, "ADMIN");
        assertThat(changes.reject(rejected).state()).isEqualTo("REJECTED");
        problem(409, "CHANGE_EXPIRED", () -> changes.approve(expired));
        assertThat(changes.get(expired).state()).isEqualTo("EXPIRED");
        for (UUID id : List.of(rejected, withdrawn)) problem(409, "CHANGE_ALREADY_DECIDED", () -> changes.approve(id));
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(changes, "expire");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM backoffice.change_requests WHERE payload IS NOT NULL", Integer.class)).isZero();
        verify(memberships, never()).grant(anyString(), any(), anyString());
    }

    @Test void personalDataIsShownOnlyToEmployeesWhoMayDecide() {
        var person = new OnboardingBeginRequest(null, "client.001", "bank", "source-1", personal("+380501234567"), null, policy("OWNER"), null, null, null);
        UUID id = changes.submit(ChangeKind.ONBOARDING_BEGIN, COMPANY, null, person, "person").changeRequestId();
        problem(400, "PHONE_REQUIRED", () -> changes.submit(ChangeKind.ONBOARDING_BEGIN, COMPANY, null,
                new OnboardingBeginRequest(null, "client.001", "bank", "source-1", personal(null), null, policy("OWNER"), null, null, null), "no-phone"));
        actAs(CHECKER, "SECURITY");
        assertThat(changes.get(id).payload()).isNull();
        assertThat(changes.list(true, 0, 50).content()).singleElement().satisfies(row -> assertThat(row.payload()).isNull());
        actAs(CHECKER, "ADMIN");
        assertThat(changes.get(id).payload().get("personal").get("phoneNum").asString()).isEqualTo("+380501234567");
        assertThat(changes.list(true, 0, 50).content()).singleElement().satisfies(row -> assertThat(row.payload()).isNull());
        actAs(CHECKER, "MANAGER");
        assertThatThrownBy(() -> changes.list(true, 0, 50)).isInstanceOf(AccessDeniedException.class);
        problem(404, "RESOURCE_NOT_FOUND", () -> changes.get(id));
        assertThat(jdbc.queryForList("SELECT detail FROM backoffice.audit_log", String.class)).noneMatch(detail -> detail != null && detail.contains("38050"));
    }

    @Test void lostOwnerNoticeIsAuditedAndDoesNotUndoTheChange() {
        UUID id = submit("notice").changeRequestId();
        when(clients.invoke(eq("notification"), any())).thenThrow(new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE"));
        actAs(CHECKER, "ADMIN");
        assertThat(changes.approve(id).state()).isEqualTo("EXECUTED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM backoffice.audit_log WHERE action = 'OWNER_NOTICE' AND result = 'FAILED'", Integer.class)).isEqualTo(1);
    }

    private ChangeRequestResponse submit(String key) { return changes.submit(ChangeKind.MEMBERSHIP_GRANT, COMPANY, null, grant(), key); }
    private static MembershipGrantRequest grant() { return new MembershipGrantRequest(USER, policy("OWNER")); }
    private static MembershipPolicy policy(String role) { return new MembershipPolicy(List.of(role), List.of(), null, null, null); }
    private static PersonalData personal(String phone) {
        try {
            var components = PersonalData.class.getRecordComponents();
            var types = java.util.Arrays.stream(components).map(java.lang.reflect.RecordComponent::getType).toArray(Class[]::new);
            var values = java.util.Arrays.stream(components).map(c -> c.getName().equals("phoneNum") ? phone : c.getName().equals("firstName") ? "Іван" : null).toArray();
            return PersonalData.class.getDeclaredConstructor(types).newInstance(values);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static AccessMembership member(String user, String role, MembershipStatus status) {
        return AccessMembership.newBuilder().setProfileId(PROFILE).setUserId(user).setLegalEntityId(COMPANY).setStatus(status)
                .setPolicy(ua.obs.access.api.v1.MembershipPolicy.newBuilder().addRoles(role)).build();
    }
    private static void actAs(UUID employee, String role) {
        var principal = new BackofficePrincipal(employee, "employee@example.test", "Employee", Set.of(role), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }
    private static void problem(int status, String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(BackofficeProblem.class, problem -> {
            assertThat(problem.httpStatus()).isEqualTo(status);
            assertThat(problem.code()).isEqualTo(code);
        });
    }
}
