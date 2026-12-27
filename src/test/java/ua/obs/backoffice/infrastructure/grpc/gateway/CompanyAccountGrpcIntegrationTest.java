package ua.obs.backoffice.infrastructure.grpc.gateway;

import static org.assertj.core.api.Assertions.*;
import io.grpc.*;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import io.netty.handler.ssl.ClientAuth;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.account.api.v1.*;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.corporate.api.v1.*;

/** Gateway contract tests use real client/server mTLS and the canonical generated APIs. */
class CompanyAccountGrpcIntegrationTest {
    static final UUID COMPANY = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID USER = UUID.fromString("019d0100-0000-7000-8000-000000000002");
    static final AtomicReference<String> lastActor = new AtomicReference<>();
    static final AtomicReference<RegisterClientRequest> registered = new AtomicReference<>();
    static final AtomicReference<ReplaceClientDetailsRequest> replaced = new AtomicReference<>();
    static final AtomicReference<ChangeClientStateRequest> changed = new AtomicReference<>();
    static final AtomicReference<BankReplacePolicyRequest> policyChanged = new AtomicReference<>();
    static final AtomicInteger calls = new AtomicInteger();
    static final AtomicInteger unavailableReads = new AtomicInteger();
    static TestTlsMaterial tls;
    static Server server;
    TestGrpcChannels channels;
    CorporateManagement corporate;
    AccountManagement accounts;
    UUID employee;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial();
        var interceptor = new ServerInterceptor() {
            @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call, Metadata metadata,
                                                                        ServerCallHandler<Q, A> next) {
                calls.incrementAndGet();
                lastActor.set(metadata.get(Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER)));
                assertThat(metadata.get(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER))).isNull();
                return next.startCall(call, metadata);
            }
        };
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                        .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(interceptor)
                .addService(new CorporateClientServiceGrpc.CorporateClientServiceImplBase() {
                    @Override public void registerClient(RegisterClientRequest request, StreamObserver<CorporateClient> observer) {
                        registered.set(request); success(observer, snapshot(request.getDetails()));
                    }
                    @Override public void readClient(ReadClientRequest request, StreamObserver<CorporateClient> observer) {
                        // The first read after a reset fails transiently; the channel's retry policy must hide it.
                        if (unavailableReads.getAndDecrement() > 0) {
                            observer.onError(Status.UNAVAILABLE.asRuntimeException());
                            return;
                        }
                        success(observer, snapshot(original()));
                    }
                    @Override public void replaceClientDetails(ReplaceClientDetailsRequest request, StreamObserver<CorporateClient> observer) {
                        replaced.set(request); success(observer, snapshot(request.getDetails()));
                    }
                    @Override public void changeClientState(ChangeClientStateRequest request, StreamObserver<CorporateClient> observer) {
                        changed.set(request); success(observer, snapshot(original()).toBuilder().setState(request.getState()).build());
                    }
                    @Override public void browseClients(BrowseClientsRequest request, StreamObserver<BrowseClientsResponse> observer) {
                        observer.onError(Status.UNAVAILABLE.withDescription("Private database connection and customer details").asRuntimeException());
                    }
                })
                .addService(new BackofficeAccountServiceGrpc.BackofficeAccountServiceImplBase() {
                    @Override public void replacePolicy(BankReplacePolicyRequest request, StreamObserver<ClientAccountPolicy> observer) {
                        policyChanged.set(request);
                        success(observer, ClientAccountPolicy.newBuilder().setClientId(request.getClientId()).setRevision(request.getExpectedRevision() + 1)
                                .setDefinition(request.getDefinition()).build());
                    }
                    @Override public void readClientPolicy(BankReadClientPolicyRequest request, StreamObserver<ClientAccountPolicy> observer) {
                        success(observer, ClientAccountPolicy.newBuilder().setClientId(request.getClientId()).build());
                    }
                    @Override public void readUserPolicy(BankReadUserPolicyRequest request, StreamObserver<UserAccountPolicy> observer) {
                        success(observer, UserAccountPolicy.newBuilder().setClientId(request.getClientId()).setUserId(request.getUserId()).build());
                    }
                    @Override public void listAccounts(BankListAccountsRequest request, StreamObserver<AccountPage> observer) {
                        success(observer, AccountPage.getDefaultInstance());
                    }
                }).build().start();
    }
    @AfterAll static void stop() throws Exception { server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); tls.close(); }

    @BeforeEach void prepare() {
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), Duration.ofSeconds(3), Map.of("corporate", "localhost:" + server.getPort(), "account", "localhost:" + server.getPort()));
        channels = new TestGrpcChannels(properties);
        var clients = new BusinessGrpcClients(properties, channels.factory());
        corporate = new CorporateManagement(clients); accounts = new AccountManagement(clients);
        employee = UUID.randomUUID(); authenticate(employee);
        registered.set(null); replaced.set(null); changed.set(null); policyChanged.set(null); calls.set(0); unavailableReads.set(0);
    }
    @AfterEach void close() { channels.close(); SecurityContextHolder.clearContext(); }

    @Test void corporateRegistrationPreservesPresenceAndScopesIdempotencyToVerifiedEmployee() {
        var details = ClientDetails.newBuilder().setKind(ClientKind.CLIENT_KIND_LIMITED_LIABILITY).setLegalName("Company").setResident(false)
                .setIdentifier(BusinessIdentifier.newBuilder().setCountryCode("UA").setScheme(IdentifierScheme.IDENTIFIER_SCHEME_EDRPOU).setValue("01234567"))
                .setBankReference(BankClientReference.newBuilder().setProviderCode("bank").setBankClientId("00001")).build();
        var response = corporate.create("new-company", details);
        assertThat(response.getClientId()).isEqualTo(COMPANY.toString());
        assertThat(registered.get().getDetails().hasResident()).isTrue();
        assertThat(registered.get().getDetails().getResident()).isFalse();
        assertThat(lastActor.get()).isEqualTo(employee.toString());
        String firstKey = registered.get().getIdempotencyKey();
        assertThat(firstKey).startsWith("backoffice:").doesNotContain(employee.toString());
        corporate.create("new-company", details);
        assertThat(registered.get().getIdempotencyKey()).isEqualTo(firstKey);
        authenticate(UUID.randomUUID()); corporate.create("new-company", details);
        assertThat(registered.get().getIdempotencyKey()).isNotEqualTo(firstKey);
    }

    @Test void corporateFullReplacementPreservesImmutableIdentityAndClearsAbsentOptionalFields() {
        var details = ClientDetails.newBuilder().setLegalName("Updated").setResident(true).build();
        corporate.replace(COMPANY, 9, "replace", details);
        var request = replaced.get();
        assertThat(request.getClientId()).isEqualTo(COMPANY.toString()); assertThat(request.getExpectedRevision()).isEqualTo(9);
        assertThat(request.getDetails().getKind()).isEqualTo(original().getKind());
        assertThat(request.getDetails().getIdentifier()).isEqualTo(original().getIdentifier());
        assertThat(request.getDetails().getBankReference()).isEqualTo(original().getBankReference());
        assertThat(request.getDetails().getLegalName()).isEqualTo("Updated");
        assertThat(request.getDetails().hasEmail()).isFalse(); assertThat(request.getDetails().hasShortName()).isFalse();
        int previous = calls.get();
        for (var forged : java.util.List.of(ClientDetails.newBuilder().setKind(ClientKind.CLIENT_KIND_JOINT_STOCK),
                ClientDetails.newBuilder().setIdentifier(BusinessIdentifier.getDefaultInstance()),
                ClientDetails.newBuilder().setBankReference(BankClientReference.getDefaultInstance())))
            problem(400, () -> corporate.replace(COMPANY, 9, "invalid", forged.build()));
        assertThat(calls.get()).isEqualTo(previous);
        corporate.changeState(COMPANY, 9, "state", "SUSPENDED");
        assertThat(changed.get().getState()).isEqualTo(ClientState.CLIENT_STATE_SUSPENDED);
    }

    @Test void transientUnavailabilityIsRetriedByTheChannel() {
        unavailableReads.set(1);
        assertThat(corporate.read(COMPANY).getClientId()).isEqualTo(COMPANY.toString());
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test void accountPoliciesCarryExactLongAmountsAndEmployeeComesOnlyFromSecurityContext() {
        var definition = PolicyDefinition.newBuilder().addLimits(PaymentLimit.newBuilder().setUserId(USER.toString())
                .setCurrencyCode("UAH").setMaxAmountMinor(Long.MAX_VALUE).setEnabled(true)).build();
        var response = accounts.replace(COMPANY, 17, "limit", definition);
        assertThat(policyChanged.get().getEmployeeId()).isEqualTo(employee.toString());
        assertThat(policyChanged.get().getDefinition().getLimits(0).getMaxAmountMinor()).isEqualTo(Long.MAX_VALUE);
        assertThat(response.getDefinition().getLimits(0).getMaxAmountMinor()).isEqualTo(Long.MAX_VALUE);
        assertThat(response.getRevision()).isEqualTo(18);
        assertThat(accounts.userPolicy(COMPANY, USER).getUserId()).isEqualTo(USER.toString());
    }

    @Test void invalidInputsNeverReachUpstreamAndUnconfiguredDependencyFailsClosed() {
        problem(400, () -> corporate.list(101, "", null, null));
        problem(400, () -> corporate.read(UUID.randomUUID()));
        problem(400, () -> corporate.changeState(COMPANY, 1, "key", "UNKNOWN"));
        problem(400, () -> accounts.list(COMPANY, 0, ""));
        problem(400, () -> accounts.userPolicy(COMPANY, UUID.randomUUID()));
        assertThat(calls.get()).isZero();
        var unconfigured = new BusinessServicesProperties(null, null, null, null, Map.of());
        try (var none = new TestGrpcChannels(unconfigured)) {
            problem(503, () -> new AccountManagement(new BusinessGrpcClients(unconfigured, none.factory())).policy(COMPANY));
        }
        problem(503, () -> corporate.list(50, "", null, null));
        SecurityContextHolder.clearContext(); problem(401, () -> corporate.read(COMPANY));
    }

    @Test void managerChangesPaymentCapsOnlyBecauseAccountRightsLiveInTheAccessService() {
        var principal = new BackofficePrincipal(employee, "manager@example.test", "Manager", Set.of("MANAGER"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, java.util.List.of()));
        var limits = PolicyDefinition.newBuilder().addLimits(PaymentLimit.newBuilder().setUserId(USER.toString())
                .setCurrencyCode("UAH").setMaxAmountMinor(10).setEnabled(true)).build();
        accounts.replace(COMPANY, 0, "manager-limits", limits);
        assertThat(policyChanged.get().getDefinition().getLimits(0).getMaxAmountMinor()).isEqualTo(10);
        assertThat(PolicyDefinition.getDescriptor().findFieldByName("rules")).isNull();
        assertThat(PolicyDefinition.getDescriptor().findFieldByName("defaults")).isNull();
    }

    private static void authenticate(UUID employeeId) {
        var principal = new BackofficePrincipal(employeeId, "employee@example.test", "Employee", Set.of("ADMIN"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, "never-forward-this-token", java.util.List.of()));
    }
    private static ClientDetails original() {
        return ClientDetails.newBuilder().setKind(ClientKind.CLIENT_KIND_LIMITED_LIABILITY).setLegalName("Company").setResident(true)
                .setEmail("company@example.test").setShortName("Old name")
                .setIdentifier(BusinessIdentifier.newBuilder().setCountryCode("UA").setScheme(IdentifierScheme.IDENTIFIER_SCHEME_EDRPOU).setValue("01234567"))
                .setBankReference(BankClientReference.newBuilder().setProviderCode("bank").setBankClientId("00001")).build();
    }
    private static CorporateClient snapshot(ClientDetails details) {
        return CorporateClient.newBuilder().setClientId(COMPANY.toString()).setDetails(details).setState(ClientState.CLIENT_STATE_ACTIVE).setRevision(9).build();
    }
    private static <T> void success(StreamObserver<T> observer, T result) { observer.onNext(result); observer.onCompleted(); }
    private static void problem(int status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BackofficeProblem.class, problem -> assertThat(problem.httpStatus()).isEqualTo(status));
    }
}
