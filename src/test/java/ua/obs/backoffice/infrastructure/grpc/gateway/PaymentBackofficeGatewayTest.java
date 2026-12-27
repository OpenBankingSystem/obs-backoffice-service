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
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.payment.api.v1.*;

class PaymentBackofficeGatewayTest {
    static final UUID EMPLOYEE = UUID.fromString("2ead3775-1dde-4385-882b-5c79f0205c44");
    static final UUID CLIENT = UUID.fromString("01991df1-1000-7000-8000-000000000003");
    static final UUID PAYMENT = UUID.fromString("01991df1-1000-7000-8000-000000000007");
    static final AtomicReference<String> METADATA_ACTOR = new AtomicReference<>();
    static TestTlsMaterial tls;
    static Server server;
    static TestGrpcChannels channels;
    static PaymentBackofficeGateway gateway;
    static Endpoint endpoint;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial(); endpoint = new Endpoint();
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(new ServerInterceptor() {
                    @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call, Metadata metadata, ServerCallHandler<Q, A> next) {
                        assertThat(call.getAttributes().get(Grpc.TRANSPORT_ATTR_SSL_SESSION)).isNotNull();
                        METADATA_ACTOR.set(metadata.get(Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER)));
                        return next.startCall(call, metadata);
                    }
                }).addService(endpoint).build().start();
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), Duration.ofSeconds(2), Map.of("payment", "localhost:" + server.getPort()));
        channels = new TestGrpcChannels(properties);
        gateway = new PaymentBackofficeGateway(new BusinessGrpcClients(properties, channels.factory()));
    }
    @BeforeEach void authenticate() {
        endpoint.list = null; endpoint.read = null; endpoint.history = null; endpoint.failure = null; METADATA_ACTOR.set(null);
        var principal = new BackofficePrincipal(EMPLOYEE, "reader@example.test", "Reader", Set.of("REGULATOR"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, java.util.List.of()));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @AfterAll static void close() throws Exception { channels.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); tls.close(); }

    @Test void delegatesOnlyVerifiedEmployeeAndExactFiltersOverMtlsAndPreserves64BitMoneyAndRevision() {
        var from = Instant.parse("2026-10-01T00:00:00.123456789Z");
        var to = Instant.parse("2026-11-01T00:00:00Z");
        var response = gateway.list(CLIENT, "DRAFT", "DOMESTIC", "UAH", from, to, 2, 25);
        assertThat(endpoint.list.getEmployeeId()).isEqualTo(EMPLOYEE.toString());
        assertThat(METADATA_ACTOR.get()).isEqualTo(EMPLOYEE.toString());
        assertThat(endpoint.list.getClientId()).isEqualTo(CLIENT.toString());
        assertThat(endpoint.list.getState()).isEqualTo(PaymentState.PAYMENT_STATE_DRAFT);
        assertThat(endpoint.list.getType()).isEqualTo(PaymentType.PAYMENT_TYPE_DOMESTIC);
        assertThat(endpoint.list.getCurrency()).isEqualTo("UAH");
        assertThat(endpoint.list.getCreatedFrom().getNanos()).isEqualTo(123456789);
        assertThat(endpoint.list.getPage()).isEqualTo(2);
        assertThat(endpoint.list.getSize()).isEqualTo(25);
        assertThat(response.getPayments(0).getData().getAmountMinor()).isEqualTo(9007199254740993L);
        assertThat(response.getPayments(0).getRevision()).isEqualTo(9007199254740995L);
        assertThat(response.getHasNext()).isFalse();
        gateway.read(PAYMENT, CLIENT);
        assertThat(endpoint.read.getEmployeeId()).isEqualTo(EMPLOYEE.toString());
        assertThat(endpoint.read.getPaymentId()).isEqualTo(PAYMENT.toString());
        assertThat(endpoint.read.getClientId()).isEqualTo(CLIENT.toString());
        gateway.history(PAYMENT, CLIENT, 3, 20);
        assertThat(endpoint.history.getEmployeeId()).isEqualTo(EMPLOYEE.toString());
        assertThat(endpoint.history.getPage()).isEqualTo(3);
        assertThat(endpoint.history.getSize()).isEqualTo(20);
    }
    @Test void rejectsInvalidFiltersBeforeAnyUpstreamCallAndDoesNotAcceptAnonymousActor() {
        for (Runnable invalid : java.util.List.<Runnable>of(
                () -> gateway.list(null, "UNSPECIFIED", null, null, null, null, 0, 50),
                () -> gateway.list(null, null, "UNSPECIFIED", null, null, null, 0, 50),
                () -> gateway.list(null, null, null, "uah", null, null, 0, 50),
                () -> gateway.list(null, null, null, null, Instant.now(), Instant.now().minusSeconds(10), 0, 50),
                () -> gateway.list(null, null, null, null, null, null, 10001, 50),
                () -> gateway.history(PAYMENT, null, 0, 101)))
            assertThatThrownBy(invalid::run).isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(400));
        assertThat(endpoint.list).isNull(); assertThat(endpoint.history).isNull();
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> gateway.read(PAYMENT, null)).isInstanceOfSatisfying(BackofficeProblem.class,
                failure -> assertThat(failure.httpStatus()).isEqualTo(401));
        assertThat(endpoint.read).isNull();
    }
    @Test void mapsMissingPaymentAndUnavailableOwnerWithoutLeakingGrpcDetails() {
        endpoint.failure = Status.NOT_FOUND.withDescription("private customer and database detail");
        assertThatThrownBy(() -> gateway.read(PAYMENT, null)).isInstanceOfSatisfying(BackofficeProblem.class,
                failure -> { assertThat(failure.httpStatus()).isEqualTo(404); assertThat(failure.getMessage()).isEqualTo("RESOURCE_NOT_FOUND"); });
        endpoint.failure = Status.UNAVAILABLE.withDescription("private certificate path");
        assertThatThrownBy(() -> gateway.history(PAYMENT, null, 0, 50)).isInstanceOfSatisfying(BackofficeProblem.class,
                failure -> { assertThat(failure.httpStatus()).isEqualTo(503); assertThat(failure.getMessage()).isEqualTo("UPSTREAM_UNAVAILABLE"); });
    }
    static class Endpoint extends PaymentBackofficeServiceGrpc.PaymentBackofficeServiceImplBase {
        volatile BackofficeListPaymentsRequest list;
        volatile BackofficeReadPaymentRequest read;
        volatile BackofficeListHistoryRequest history;
        volatile Status failure;
        @Override public void listPayments(BackofficeListPaymentsRequest request, StreamObserver<PaymentPage> observer) {
            list = request; respond(observer, PaymentPage.newBuilder().addPayments(payment()).setPage(request.getPage()).setSize(request.getSize()).build());
        }
        @Override public void readPayment(BackofficeReadPaymentRequest request, StreamObserver<Payment> observer) { read = request; respond(observer, payment()); }
        @Override public void listHistory(BackofficeListHistoryRequest request, StreamObserver<BackofficePaymentHistoryPage> observer) {
            history = request; respond(observer, BackofficePaymentHistoryPage.newBuilder().setPage(request.getPage()).setSize(request.getSize()).build());
        }
        <T> void respond(StreamObserver<T> observer, T value) {
            if (failure != null) { observer.onError(failure.asRuntimeException()); return; }
            observer.onNext(value); observer.onCompleted();
        }
        static Payment payment() { return Payment.newBuilder().setId(PAYMENT.toString()).setClientId(CLIENT.toString())
                .setRevision(9007199254740995L).setState(PaymentState.PAYMENT_STATE_DRAFT)
                .setData(PaymentData.newBuilder().setType(PaymentType.PAYMENT_TYPE_DOMESTIC).setAmountMinor(9007199254740993L)).build(); }
    }
}
