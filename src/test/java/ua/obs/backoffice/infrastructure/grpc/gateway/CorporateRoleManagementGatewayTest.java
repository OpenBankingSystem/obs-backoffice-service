package ua.obs.backoffice.infrastructure.grpc.gateway;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.access.api.v1.*;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;

/** Real mTLS, generated owner APIs, actor propagation and employee-scoped receipts. */
class CorporateRoleManagementGatewayTest {
    static final String COMPANY = "01900000-0000-7000-8000-000000000011";
    static final String OTHER_COMPANY = "01900000-0000-7000-8000-000000000012";
    static final AtomicReference<RegisterRoleRequest> created = new AtomicReference<>();
    static final AtomicReference<ReplaceRoleRequest> replaced = new AtomicReference<>();
    static final AtomicReference<ListRolesRequest> listed = new AtomicReference<>();
    static final AtomicReference<String> actor = new AtomicReference<>();
    static final AtomicReference<String> responseCompany = new AtomicReference<>(COMPANY);
    static final AtomicInteger calls = new AtomicInteger();
    static TestTlsMaterial tls;
    static Server server;
    TestGrpcChannels channels;
    CorporateRoleManagementGateway roles;
    BusinessAudit audit;
    UUID employee;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial();
        var interceptor = new ServerInterceptor() {
            @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call, Metadata metadata,
                    ServerCallHandler<Q, A> next) {
                calls.incrementAndGet();
                actor.set(metadata.get(Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER)));
                assertThat(metadata.get(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER))).isNull();
                return next.startCall(call, metadata);
            }
        };
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                        .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(interceptor).addService(new AccessAdministrationServiceGrpc.AccessAdministrationServiceImplBase() {
                    @Override public void registerRole(RegisterRoleRequest request, StreamObserver<AccessRole> observer) {
                        created.set(request);
                        success(observer, role(request.getName(), 1).toBuilder().addAllPermissions(request.getPermissionsList()).build());
                    }
                    @Override public void replaceRole(ReplaceRoleRequest request, StreamObserver<AccessRole> observer) {
                        replaced.set(request);
                        if (request.getExpectedRevision() == 99) {
                            observer.onError(Status.ABORTED.withDescription("Private internal role details").asRuntimeException());
                            return;
                        }
                        success(observer, role(request.getName(), request.getExpectedRevision() + 1).toBuilder()
                                .addAllPermissions(request.getPermissionsList()).build());
                    }
                    @Override public void getRole(GetRoleRequest request, StreamObserver<AccessRole> observer) {
                        success(observer, role(request.getName(), 3));
                    }
                    @Override public void listRoles(ListRolesRequest request, StreamObserver<ListRolesResponse> observer) {
                        listed.set(request);
                        success(observer, ListRolesResponse.newBuilder().addRoles(role("VIEWER", 3)).setNextPageToken("VIEWER").build());
                    }
                    @Override public void listPermissionDefinitions(ListPermissionDefinitionsRequest request, StreamObserver<ListPermissionDefinitionsResponse> observer) {
                        success(observer, ListPermissionDefinitionsResponse.newBuilder().addPermissions(permission()).build());
                    }
                }).build().start();
    }

    @AfterAll static void stop() throws Exception {
        if (server != null) server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        if (tls != null) tls.close();
    }

    @BeforeEach void configure() {
        employee = UUID.randomUUID();
        authenticate(employee);
        calls.set(0); created.set(null); replaced.set(null); listed.set(null); responseCompany.set(COMPANY);
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), Duration.ofMillis(1500), Map.of("access", "localhost:" + server.getPort()));
        channels = new TestGrpcChannels(properties);
        audit = mock(BusinessAudit.class);
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        roles = new CorporateRoleManagementGateway(new BusinessGrpcClients(properties, channels.factory()), audit);
    }

    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); channels.close(); }

    @Test void createsCompanyRoleWithVerifiedActorAndStableEmployeeScopedIdempotency() {
        var body = RegisterRoleRequest.newBuilder().setName("TREASURER").addPermissions(permission()).build();
        assertThat(roles.create(COMPANY, body, "role-create").getName()).isEqualTo("TREASURER");
        assertThat(created.get().getLegalEntityId()).isEqualTo(COMPANY);
        assertThat(created.get().getPermissionsList()).containsExactly(permission());
        assertThat(actor.get()).isEqualTo(employee.toString());
        String scoped = created.get().getIdempotencyKey();
        assertThat(scoped).isEqualTo(BusinessRequestContext.idempotencyKey("role-create"));
        roles.create(COMPANY, body, "role-create");
        assertThat(created.get().getIdempotencyKey()).isEqualTo(scoped);
        authenticate(UUID.randomUUID());
        roles.create(COMPANY, body, "role-create");
        assertThat(created.get().getIdempotencyKey()).isNotEqualTo(scoped);
        verify(audit, times(3)).execute(eq("CORPORATE_ROLE_CREATE"), eq("company:" + COMPANY + " role:TREASURER"), any());
    }

    @Test void fullReplacementPreservesExactRevisionAndEmptyListClearsGrants() {
        long revision = 9007199254740993L;
        var result = roles.replace(COMPANY, "TREASURER", ReplaceRoleRequest.newBuilder().setExpectedRevision(revision).build(), "clear-grants");
        assertThat(replaced.get().getName()).isEqualTo("TREASURER");
        assertThat(replaced.get().getLegalEntityId()).isEqualTo(COMPANY);
        assertThat(replaced.get().getExpectedRevision()).isEqualTo(revision);
        assertThat(replaced.get().getPermissionsList()).isEmpty();
        assertThat(result.getRevision()).isEqualTo(revision + 1);
        assertThat(result.getPermissionsList()).isEmpty();
        assertThat(actor.get()).isEqualTo(employee.toString());
        problem(409, () -> roles.replace(COMPANY, "TREASURER", ReplaceRoleRequest.newBuilder().setExpectedRevision(99).build(), "conflict"));
    }

    @Test void companyRolePagingAndPermissionCatalogueUseTheCanonicalOwnerApi() {
        var page = roles.list(COMPANY, 25, "OPERATOR");
        assertThat(listed.get().getLegalEntityId()).isEqualTo(COMPANY);
        assertThat(listed.get().getPageSize()).isEqualTo(25);
        assertThat(listed.get().getPageToken()).isEqualTo("OPERATOR");
        assertThat(page.getNextPageToken()).isEqualTo("VIEWER");
        assertThat(roles.get(COMPANY, "VIEWER").getRevision()).isEqualTo(3);
        assertThat(roles.permissions().getPermissionsList()).containsExactly(permission());
        verify(audit).execute(eq("CORPORATE_PERMISSION_DEFINITIONS_READ"), eq("corporate-permissions"), any());
    }

    @Test void invalidScopeNamesRevisionAndReceiptsNeverReachOwner() {
        problem(400, () -> roles.get(UUID.randomUUID().toString(), "VIEWER"));
        problem(400, () -> roles.get(COMPANY, "viewer"));
        problem(400, () -> roles.list(COMPANY, 101, ""));
        problem(400, () -> roles.list(COMPANY, 25, "forged-token"));
        problem(400, () -> roles.create(COMPANY, RegisterRoleRequest.newBuilder().setLegalEntityId(OTHER_COMPANY).setName("VIEWER").build(), "create"));
        problem(400, () -> roles.replace(COMPANY, "VIEWER", ReplaceRoleRequest.newBuilder().setExpectedRevision(1).setLegalEntityId(OTHER_COMPANY).build(), "replace"));
        problem(400, () -> roles.replace(COMPANY, "VIEWER", ReplaceRoleRequest.newBuilder().setExpectedRevision(1).setName("OWNER").build(), "replace"));
        problem(400, () -> roles.replace(COMPANY, "VIEWER", ReplaceRoleRequest.getDefaultInstance(), "replace"));
        problem(400, () -> roles.create(COMPANY, RegisterRoleRequest.newBuilder().setName("VIEWER").build(), "bad key"));
        assertThat(calls.get()).isZero();
    }

    @Test void refusesForeignCompanyResponsesRatherThanExposingThem() {
        responseCompany.set(OTHER_COMPANY);
        problem(503, () -> roles.get(COMPANY, "VIEWER"));
        problem(503, () -> roles.list(COMPANY, 50, ""));
        problem(503, () -> roles.create(COMPANY, RegisterRoleRequest.newBuilder().setName("VIEWER").build(), "create"));
    }

    private static RolePermission permission() { return RolePermission.newBuilder().setFeatureCode("PAYMENTS_CREATE").setAction("CREATE").build(); }
    private static AccessRole role(String name, long revision) { return AccessRole.newBuilder().setLegalEntityId(responseCompany.get()).setName(name).setRevision(revision).build(); }
    private static void authenticate(UUID employee) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new BackofficePrincipal(employee, "admin@example.test", "Admin", Set.of("ADMIN"), Instant.now(), "127.0.0.1"), "never-forward-this-token", List.of()));
    }
    private static <T> void success(StreamObserver<T> observer, T result) { observer.onNext(result); observer.onCompleted(); }
    private static void problem(int status, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(BackofficeProblem.class, error -> assertThat(error.httpStatus()).isEqualTo(status));
    }
}
