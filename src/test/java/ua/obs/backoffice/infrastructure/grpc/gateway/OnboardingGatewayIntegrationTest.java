package ua.obs.backoffice.infrastructure.grpc.gateway;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.grpc.*;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import io.netty.handler.ssl.ClientAuth;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.access.api.v1.MembershipPolicy;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.corporate.api.v1.ClientDetails;
import ua.obs.onboarding.api.v1.*;
import ua.obs.userprofile.api.v1.PersonalData;

/** Exercises the canonical Onboarding contract through production channels, mTLS and actor interception. */
class OnboardingGatewayIntegrationTest {
    static final String COMPANY = "019d0100-0000-7000-8000-000000000001";
    static final String OTHER_COMPANY = "019d0100-0000-7000-8000-000000000002";
    static final String WORKFLOW = "019d0100-0000-7000-8000-000000000003";
    static final String MIGRATION = "019d0100-0000-7000-8000-000000000004";
    static final UUID EMPLOYEE = UUID.fromString("14ae1910-dc95-4296-93da-753daeea22df");
    static final AtomicReference<String> ACTOR = new AtomicReference<>();
    static TestTlsMaterial tls;
    static Server server;
    static Endpoint endpoint;
    static TestGrpcChannels channels;
    AuditTrail audit;
    OnboardingGateway gateway;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial(); endpoint = new Endpoint();
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                        .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(new ServerInterceptor() {
                    @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call, Metadata metadata,
                                                                                ServerCallHandler<Q, A> next) {
                        assertThat(call.getAttributes().get(Grpc.TRANSPORT_ATTR_SSL_SESSION)).isNotNull();
                        ACTOR.set(metadata.get(Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER)));
                        assertThat(metadata.get(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER))).isNull();
                        return next.startCall(call, metadata);
                    }
                }).addService(endpoint).build().start();
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), Duration.ofSeconds(3), Map.of("onboarding", "localhost:" + server.getPort()));
        channels = new TestGrpcChannels(properties);
    }

    @BeforeEach void prepare() {
        endpoint.clear(); ACTOR.set(null); audit = mock(AuditTrail.class);
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), Duration.ofSeconds(3), Map.of("onboarding", "localhost:" + server.getPort()));
        gateway = new OnboardingGateway(new BusinessGrpcClients(properties, channels.factory()), new BusinessAudit(audit));
        authenticate(EMPLOYEE);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @AfterAll static void stop() throws Exception { channels.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); tls.close(); }

    @Test void verifiedEmployeeScopesKeysAndExactApprovedMembershipSnapshotTravelsOverMtls() {
        var incoming = BeginOnboardingRequest.newBuilder().setIdempotencyKey("forged-key")
                .setSourceSystem("bank").setSourceSubjectId("private-source-id").setLoginIdentifier("customer-login")
                .setPersonal(PersonalData.newBuilder().setFirstName("Іван").setLastName("Петренко").setPhoneNum("+380501234567"))
                .setMembershipPolicy(MembershipPolicy.newBuilder().addRoles("VIEWER").setPositionDisplayName("Approved position")).build();
        assertThat(gateway.begin(COMPANY, incoming, "create-customer").getOnboardingId()).isEqualTo(WORKFLOW);
        assertThat(endpoint.begin.getLegalEntityId()).isEqualTo(COMPANY);
        assertThat(endpoint.begin.getIdempotencyKey()).isEqualTo(BusinessRequestContext.idempotencyKey("create-customer"));
        assertThat(endpoint.begin.getMembershipPolicy()).isEqualTo(incoming.getMembershipPolicy());
        assertThat(endpoint.begin.getPersonal()).isEqualTo(incoming.getPersonal());
        assertThat(ACTOR.get()).isEqualTo(EMPLOYEE.toString());
        String key = endpoint.begin.getIdempotencyKey();
        gateway.begin(COMPANY, incoming, "create-customer");
        assertThat(endpoint.begin.getIdempotencyKey()).isEqualTo(key);
        authenticate(UUID.randomUUID()); gateway.begin(COMPANY, incoming, "create-customer");
        assertThat(endpoint.begin.getIdempotencyKey()).isNotEqualTo(key);
        var details = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(audit, times(6)).record(anyString(), isNull(), eq("ONBOARDING_BEGIN"), anyString(), details.capture());
        assertThat(details.getAllValues()).allSatisfy(value -> assertThat(value)
                .contains("company:" + COMPANY).doesNotContain("customer-login", "private-source-id", "Іван", "+380501234567", "secret-from-owner"));
    }

    @Test void migrationForwardsPinnedRulesAndLegacySnapshotWithoutInventingEffectivePolicy() {
        var incoming = BeginCompanyMigrationRequest.newBuilder().setIdempotencyKey("untrusted-key")
                .setLegalEntityId(COMPANY).setSourceSystem("legacy-bank").setRulesVersion("approved-2026-10")
                .addEmployees(MigrationEmployee.newBuilder().setSourceSubjectId("source-001").setLoginIdentifier("user.001")
                        .setPersonal(PersonalData.newBuilder().setFirstName("Олена").setPhoneNum("+380501234568")).addLegacyRoles("LEGACY_OWNER")
                        .addLegacyPermissions("LEGACY_PAYMENTS_APPROVE")).build();
        gateway.beginMigration(incoming, "migration-key");
        assertThat(endpoint.beginMigration.getRulesVersion()).isEqualTo("approved-2026-10");
        assertThat(endpoint.beginMigration.getEmployeesList()).isEqualTo(incoming.getEmployeesList());
        assertThat(endpoint.beginMigration.getIdempotencyKey()).isEqualTo(BusinessRequestContext.idempotencyKey("migration-key"));
        assertThat(MigrationEmployee.getDescriptor().findFieldByName("membership_policy")).isNull();
        assertThat(ACTOR.get()).isEqualTo(EMPLOYEE.toString());
    }

    @Test void readResumeAndMigrationReadUseOriginalWorkflowIdsAndNoNewPolicyOrIdempotencyInputs() {
        gateway.read(WORKFLOW); gateway.resume(WORKFLOW); gateway.readMigration(MIGRATION);
        assertThat(endpoint.read.getOnboardingId()).isEqualTo(WORKFLOW);
        assertThat(endpoint.resume.getOnboardingId()).isEqualTo(WORKFLOW);
        assertThat(endpoint.readMigration.getMigrationId()).isEqualTo(MIGRATION);
        assertThat(ResumeOnboardingRequest.getDescriptor().getFields()).hasSize(1);
        verify(audit).record(eq(EMPLOYEE.toString()), isNull(), eq("ONBOARDING_RESUME"), eq("SUCCESS"), contains("onboarding:" + WORKFLOW));
    }

    @Test void invalidCompanyScopeAndBatchSelectionsNeverReachOwner() {
        problem(400, () -> gateway.begin(COMPANY, BeginOnboardingRequest.newBuilder().setLegalEntityId(OTHER_COMPANY).build(), "key"));
        problem(400, () -> gateway.begin(UUID.randomUUID().toString(), BeginOnboardingRequest.getDefaultInstance(), "key"));
        var employee = MigrationEmployee.newBuilder().setSourceSubjectId("source").build();
        problem(400, () -> gateway.beginMigration(BeginCompanyMigrationRequest.newBuilder().addEmployees(employee).build(), "key"));
        problem(400, () -> gateway.beginMigration(BeginCompanyMigrationRequest.newBuilder().setLegalEntityId(COMPANY)
                .setCompanyDetails(ClientDetails.getDefaultInstance()).addEmployees(employee).build(), "key"));
        problem(400, () -> gateway.beginMigration(BeginCompanyMigrationRequest.newBuilder().setLegalEntityId(COMPANY).build(), "key"));
        assertThat(endpoint.begin).isNull(); assertThat(endpoint.beginMigration).isNull();
        // Without a phone the customer could never receive the activation secret.
        problem(400, () -> gateway.begin(COMPANY, BeginOnboardingRequest.newBuilder().setLoginIdentifier("customer").build(), "key"));
        problem(400, () -> gateway.beginMigration(BeginCompanyMigrationRequest.newBuilder().setLegalEntityId(COMPANY).addEmployees(employee).build(), "key"));
        assertThat(endpoint.begin).isNull(); assertThat(endpoint.beginMigration).isNull();
        verifyNoInteractions(audit);
    }

    @Test void anonymousAndUnavailableAccessFailClosedAndOwnerConflictsHideRemoteDetails() {
        SecurityContextHolder.clearContext(); problem(401, () -> gateway.read(WORKFLOW));
        assertThat(endpoint.read).isNull(); authenticate(EMPLOYEE);
        endpoint.failure = Status.FAILED_PRECONDITION.withDescription("private activation and database material");
        assertThatThrownBy(() -> gateway.read(WORKFLOW)).isInstanceOfSatisfying(BackofficeProblem.class, failure -> {
            assertThat(failure.httpStatus()).isEqualTo(409); assertThat(failure.code()).isEqualTo("UPSTREAM_CONFLICT");
        });
        var empty = new BusinessServicesProperties(null, null, null, null, Map.of());
        try (var noChannels = new TestGrpcChannels(empty)) {
            var unconfigured = new OnboardingGateway(new BusinessGrpcClients(empty, noChannels.factory()), new BusinessAudit(audit));
            problem(503, () -> unconfigured.read(WORKFLOW));
        }
    }

    private static void authenticate(UUID employee) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BackofficePrincipal(employee, "admin@example.test", "Admin", Set.of("ADMIN"), Instant.now(), "127.0.0.1"),
                "never-forward-human-bearer", List.of()));
    }
    private static void problem(int status, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(status));
    }
    static class Endpoint extends OnboardingServiceGrpc.OnboardingServiceImplBase {
        volatile BeginOnboardingRequest begin;
        volatile GetOnboardingRequest read;
        volatile ResumeOnboardingRequest resume;
        volatile BeginCompanyMigrationRequest beginMigration;
        volatile GetCompanyMigrationRequest readMigration;
        volatile Status failure;
        void clear() { begin = null; read = null; resume = null; beginMigration = null; readMigration = null; failure = null; }
        @Override public void beginOnboarding(BeginOnboardingRequest request, StreamObserver<Onboarding> observer) { begin = request; reply(observer, workflow()); }
        @Override public void getOnboarding(GetOnboardingRequest request, StreamObserver<Onboarding> observer) { read = request; reply(observer, workflow()); }
        @Override public void resumeOnboarding(ResumeOnboardingRequest request, StreamObserver<Onboarding> observer) { resume = request; reply(observer, workflow()); }
        @Override public void beginCompanyMigration(BeginCompanyMigrationRequest request, StreamObserver<CompanyMigration> observer) { beginMigration = request; reply(observer, migration()); }
        @Override public void getCompanyMigration(GetCompanyMigrationRequest request, StreamObserver<CompanyMigration> observer) { readMigration = request; reply(observer, migration()); }
        <T> void reply(StreamObserver<T> observer, T value) {
            if (failure != null) { observer.onError(failure.asRuntimeException()); return; }
            observer.onNext(value); observer.onCompleted();
        }
        static Onboarding workflow() { return Onboarding.newBuilder().setOnboardingId(WORKFLOW).setLegalEntityId(COMPANY)
                .setState(OnboardingState.ONBOARDING_STATE_COMPLETED).setActivationSecret("secret-from-owner").build(); }
        static CompanyMigration migration() { return CompanyMigration.newBuilder().setMigrationId(MIGRATION).setLegalEntityId(COMPANY).addEmployees(workflow()).build(); }
    }
}
