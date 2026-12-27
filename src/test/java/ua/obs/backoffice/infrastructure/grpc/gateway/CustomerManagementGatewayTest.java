package ua.obs.backoffice.infrastructure.grpc.gateway;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.google.protobuf.FieldMask;
import ua.obs.auth.api.v1.*;
import ua.obs.userprofile.api.v1.*;
import ua.obs.access.api.v1.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;

class CustomerManagementGatewayTest {
    static final String USER = "01900000-0000-7000-8000-000000000001";
    static final String COMPANY = "01900000-0000-7000-8000-000000000011";
    static final String OTHER_COMPANY = "01900000-0000-7000-8000-000000000012";
    static final String PROFILE = "01900000-0000-7000-8000-000000000021";
    final AtomicReference<ProvisionCustomerIdentityRequest> provisioned = new AtomicReference<>();
    final AtomicReference<CreateUserRequest> created = new AtomicReference<>();
    final AtomicReference<UpdateUserRequest> updated = new AtomicReference<>();
    final AtomicReference<GetUserRequest> settingsRead = new AtomicReference<>();
    final AtomicReference<UpdateSettingsRequest> settingsPatched = new AtomicReference<>();
    final AtomicReference<SetIdentityStatusRequest> status = new AtomicReference<>();
    final AtomicReference<GrantMembershipRequest> granted = new AtomicReference<>();
    final AtomicReference<ReplaceMembershipRequest> replaced = new AtomicReference<>();
    final AtomicReference<ListMembershipsRequest> listed = new AtomicReference<>();
    Server server;
    ManagedChannel channel;
    BusinessGrpcClients clients;
    BusinessAudit audit;
    CustomerManagementGateway users;
    MembershipManagementGateway memberships;
    UUID employee;

    @BeforeEach void configure() throws Exception {
        employee = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BackofficePrincipal(employee, "employee@example.test", "Працівник", Set.of("ADMIN"), Instant.now(), "127.0.0.1"), null, java.util.List.of()));
        server = NettyServerBuilder.forPort(0).addService(new CustomerIdentityServiceGrpc.CustomerIdentityServiceImplBase() {
            @Override public void provisionCustomerIdentity(ProvisionCustomerIdentityRequest request, StreamObserver<ProvisionCustomerIdentityResponse> observer) {
                provisioned.set(request); reply(observer, ProvisionCustomerIdentityResponse.newBuilder().setUserId(USER).setStatus(IdentityStatus.IDENTITY_STATUS_PENDING_ACTIVATION).build());
            }
        }).addService(new CustomerIdentityAdministrationServiceGrpc.CustomerIdentityAdministrationServiceImplBase() {
            @Override public void setIdentityStatus(SetIdentityStatusRequest request, StreamObserver<CustomerIdentity> observer) {
                status.set(request); reply(observer, CustomerIdentity.newBuilder().setUserId(USER).setStatus(request.getStatus()).setSecurityVersion(request.getExpectedSecurityVersion() + 1).build());
            }
        }).addService(new UserProfileServiceGrpc.UserProfileServiceImplBase() {
            @Override public void createUser(CreateUserRequest request, StreamObserver<UserProfile> observer) {
                created.set(request); reply(observer, UserProfile.newBuilder().setUserId(request.getUserId()).setVersion(1).setPersonal(request.getPersonal()).build());
            }
            @Override public void updateUser(UpdateUserRequest request, StreamObserver<UserProfile> observer) {
                updated.set(request); reply(observer, UserProfile.newBuilder().setUserId(request.getUserId()).setVersion(request.getExpectedVersion() + 1).setPersonal(request.getPersonal()).build());
            }
            @Override public void getSettings(GetUserRequest request, StreamObserver<UserSettingsView> observer) {
                settingsRead.set(request); reply(observer, UserSettingsView.newBuilder().setUserId(request.getUserId()).setVersion(7)
                        .setSettings(UserSettings.newBuilder().setTheme("SYSTEM")).build());
            }
            @Override public void patchSettings(UpdateSettingsRequest request, StreamObserver<UserSettingsView> observer) {
                settingsPatched.set(request); reply(observer, UserSettingsView.newBuilder().setUserId(request.getUserId())
                        .setVersion(request.getExpectedVersion() + 1).setSettings(request.getSettings()).build());
            }
        }).addService(new AccessAdministrationServiceGrpc.AccessAdministrationServiceImplBase() {
            @Override public void getMembership(GetMembershipRequest request, StreamObserver<AccessMembership> observer) {
                reply(observer, AccessMembership.newBuilder().setProfileId(PROFILE).setUserId(USER).setLegalEntityId(COMPANY).setRevision(2).build());
            }
            @Override public void grantMembership(GrantMembershipRequest request, StreamObserver<AccessMembership> observer) {
                granted.set(request); reply(observer, AccessMembership.newBuilder().setProfileId(PROFILE).setUserId(USER).setLegalEntityId(request.getLegalEntityId()).setPolicy(request.getPolicy()).build());
            }
            @Override public void replaceMembership(ReplaceMembershipRequest request, StreamObserver<AccessMembership> observer) {
                replaced.set(request); reply(observer, AccessMembership.newBuilder().setProfileId(PROFILE).setUserId(USER).setLegalEntityId(COMPANY).setStatus(request.getStatus()).setRevision(request.getExpectedRevision() + 1).build());
            }
            @Override public void listMemberships(ListMembershipsRequest request, StreamObserver<ListMembershipsResponse> observer) {
                listed.set(request); reply(observer, ListMembershipsResponse.getDefaultInstance());
            }
        }).build().start();
        channel = NettyChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
        clients = mock(BusinessGrpcClients.class); audit = mock(BusinessAudit.class);
        when(clients.invoke(anyString(), any())).thenAnswer(invocation -> ((Function<io.grpc.Channel, ?>) invocation.getArgument(1)).apply(channel));
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(2)).get());
        users = new CustomerManagementGateway(clients, audit);
        memberships = new MembershipManagementGateway(clients, audit);
    }
    @AfterEach void cleanup() throws Exception {
        SecurityContextHolder.clearContext();
        if (channel != null) channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        if (server != null) server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }
    @Test void onboardingUsesExplicitRecoverableStepsAndEmployeeScopedKeys() throws Exception {
        var first = users.provision(ProvisionCustomerIdentityRequest.newBuilder().setSourceSystem("bank")
                .setSourceSubjectId("opaque-source").build(), "onboarding-identity");
        assertThat(first.getUserId()).isEqualTo(USER);
        assertThat(provisioned.get().getIdempotencyKey()).isEqualTo(BusinessRequestContext.idempotencyKey("onboarding-identity"));
        users.create(CreateUserRequest.newBuilder().setUserId(USER)
                .setPersonal(PersonalData.newBuilder().setFirstName("Іван").setLastName("Петренко")).build(), "onboarding-profile");
        assertThat(created.get().getUserId()).isEqualTo(USER);
        assertThat(created.get().getUserId()).isNotEqualTo(employee.toString());
        verify(audit).execute(eq("CUSTOMER_IDENTITY_PROVISION"), eq("customer-identities"), any());
        verify(audit).execute(eq("CUSTOMER_PROFILE_CREATE"), eq("customer-user:" + USER), any());
    }
    @Test void profilePatchPreservesFieldMaskVersionAndRejectsContradictoryIds() throws Exception {
        users.update(USER, UpdateUserRequest.newBuilder().setExpectedVersion(7).setPersonal(PersonalData.newBuilder().setEmail("new@example.test"))
                .setUpdateMask(FieldMask.newBuilder().addPaths("email")).build(), "patch-user");
        assertThat(updated.get().getExpectedVersion()).isEqualTo(7);
        assertThat(updated.get().getUpdateMask().getPathsList()).containsExactly("email");
        assertThatThrownBy(() -> users.update(USER, UpdateUserRequest.newBuilder().setUserId("01900000-0000-7000-8000-000000000002").build(), "bad"))
                .isInstanceOf(BackofficeProblem.class);
        assertThatThrownBy(() -> users.get(employee.toString())).isInstanceOf(BackofficeProblem.class);
    }
    @Test void globalIdentityMutationUsesVerifiedEmployeeAndRejectsActorSpoofing() throws Exception {
        users.identityStatus(USER, SetIdentityStatusRequest.newBuilder().setExpectedSecurityVersion(3)
                .setStatus(IdentityStatus.IDENTITY_STATUS_BLOCKED).build(), "block-user");
        assertThat(status.get().getActorEmployeeId()).isEqualTo(employee.toString());
        assertThat(status.get().getUserId()).isEqualTo(USER);
        assertThat(status.get().getExpectedSecurityVersion()).isEqualTo(3);
        assertThatThrownBy(() -> users.identityStatus(USER, SetIdentityStatusRequest.newBuilder()
                .setActorEmployeeId(UUID.randomUUID().toString()).build(), "spoof")).isInstanceOf(BackofficeProblem.class);
    }
    @Test void settingsUsesSafeRpcVersionMaskAndSubjectFromPathWithEmployeeScopedIdempotency() {
        assertThat(users.settings(USER).getSettings().getTheme()).isEqualTo("SYSTEM");
        assertThat(settingsRead.get().getUserId()).isEqualTo(USER);
        var patch = UpdateSettingsRequest.newBuilder().setExpectedVersion(7).setSettings(UserSettings.newBuilder().setTheme("DARK")
                .setLastCompanyId("")).setUpdateMask(FieldMask.newBuilder().addPaths("theme").addPaths("last_company_id")).build();
        var result = users.patchSettings(USER, patch, "patch-preferences");
        assertThat(result.getVersion()).isEqualTo(8);
        assertThat(settingsPatched.get().getUserId()).isEqualTo(USER);
        assertThat(settingsPatched.get().getExpectedVersion()).isEqualTo(7);
        assertThat(settingsPatched.get().getUpdateMask().getPathsList()).containsExactly("theme", "last_company_id");
        String firstKey = settingsPatched.get().getIdempotencyKey();
        assertThat(firstKey).isEqualTo(BusinessRequestContext.idempotencyKey("patch-preferences"));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BackofficePrincipal(UUID.randomUUID(), "other@example.test", "Other", Set.of("ADMIN"), Instant.now(), "127.0.0.1"), null, java.util.List.of()));
        users.patchSettings(USER, patch, "patch-preferences");
        assertThat(settingsPatched.get().getIdempotencyKey()).isNotEqualTo(firstKey);
        verify(audit).execute(eq("CUSTOMER_SETTINGS_READ"), eq("customer-user:" + USER), any());
        verify(audit, times(2)).execute(eq("CUSTOMER_SETTINGS_UPDATE"), eq("customer-user:" + USER), any());
    }
    @Test void settingsRejectsMissingVersionUnknownOrRepeatedMasksUnmaskedValuesAndBodySubjectBeforeOwner() {
        var valid = UpdateSettingsRequest.newBuilder().setExpectedVersion(7).setSettings(UserSettings.newBuilder().setTheme("DARK"))
                .setUpdateMask(FieldMask.newBuilder().addPaths("theme")).build();
        for (UpdateSettingsRequest patch : java.util.List.of(valid.toBuilder().setUserId(USER).build(), valid.toBuilder().setExpectedVersion(0).build(),
                valid.toBuilder().clearSettings().build(), valid.toBuilder().clearUpdateMask().build(),
                valid.toBuilder().setUpdateMask(FieldMask.newBuilder().addPaths("personal")).build(),
                valid.toBuilder().setUpdateMask(FieldMask.newBuilder().addPaths("theme").addPaths("theme")).build(),
                valid.toBuilder().setSettings(valid.getSettings().toBuilder().setLanguage("uk")).build(),
                valid.toBuilder().setSettings(valid.getSettings().toBuilder().setTableSettingsJson("x".repeat(16 * 1024 + 1)))
                        .setUpdateMask(FieldMask.newBuilder().addPaths("theme").addPaths("table_settings_json")).build()))
            assertThatThrownBy(() -> users.patchSettings(USER, patch, "invalid")).isInstanceOfSatisfying(BackofficeProblem.class,
                    failure -> assertThat(failure.httpStatus()).isEqualTo(400));
        assertThat(settingsPatched.get()).isNull(); verifyNoInteractions(clients);
    }
    @Test void companyMembershipRoutesCannotReadOrModifyAnotherCompany() throws Exception {
        assertThat(memberships.get(COMPANY, PROFILE).getLegalEntityId()).isEqualTo(COMPANY);
        assertThatThrownBy(() -> memberships.get(OTHER_COMPANY, PROFILE)).isInstanceOfSatisfying(BackofficeProblem.class, problem -> assertThat(problem.httpStatus()).isEqualTo(404));
        var block = ReplaceMembershipRequest.newBuilder().setExpectedRevision(2).setStatus(MembershipStatus.MEMBERSHIP_STATUS_BLOCKED)
                .setPolicy(MembershipPolicy.getDefaultInstance()).build();
        assertThatThrownBy(() -> memberships.replace(OTHER_COMPANY, PROFILE, block, "wrong-company"))
                .isInstanceOfSatisfying(BackofficeProblem.class, problem -> assertThat(problem.httpStatus()).isEqualTo(404));
        assertThat(replaced.get()).isNull();
        memberships.replace(COMPANY, PROFILE, block, "block-membership");
        assertThat(replaced.get().getExpectedRevision()).isEqualTo(2);
        assertThat(replaced.get().getProfileId()).isEqualTo(PROFILE);
    }
    @Test void grantsAndListsPassExactCustomerAndCompanyScope() throws Exception {
        memberships.grant(COMPANY, GrantMembershipRequest.newBuilder().setUserId(USER)
                .setPolicy(MembershipPolicy.newBuilder().addRoles("VIEWER")).build(), "grant-membership");
        assertThat(granted.get().getLegalEntityId()).isEqualTo(COMPANY);
        assertThat(granted.get().getPolicy().getRolesList()).containsExactly("VIEWER");
        memberships.list(COMPANY, USER, 25, "opaque-token");
        assertThat(listed.get().getLegalEntityId()).isEqualTo(COMPANY);
        assertThat(listed.get().getUserId()).isEqualTo(USER);
        assertThat(listed.get().getPageToken()).isEqualTo("opaque-token");
    }
    private static <T> void reply(StreamObserver<T> observer, T value) { observer.onNext(value); observer.onCompleted(); }
}
