package ua.obs.backoffice.infrastructure.grpc.gateway;

import static org.assertj.core.api.Assertions.*;

import com.google.protobuf.ByteString;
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
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.report.api.v1.*;

class ActivityReportGatewayTest {
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final ActivityReportRequest SELECTION = ActivityReportRequest.newBuilder()
            .setClientId(UUID.randomUUID().toString()).setUserId(UUID.randomUUID().toString())
            .setFrom("2026-10-01").setTo("2026-10-25").setEmployeeId("forged").build();
    private static final Endpoint endpoint = new Endpoint();
    private static TestTlsMaterial tls;
    private static Server server;
    private static TestGrpcChannels channels;
    private static ActivityReportGateway gateway;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial();
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(
                        tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(new ServerInterceptor() {
                    @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call,
                            Metadata metadata, ServerCallHandler<Q, A> next) {
                        endpoint.actor = metadata.get(Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER));
                        endpoint.timeout = Context.current().getDeadline().timeRemaining(TimeUnit.MILLISECONDS);
                        return next.startCall(call, metadata);
                    }
                }).addService(endpoint).build().start();
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(),
                tls.clientPrivateKey().toString(), tls.ca().toString(), Duration.ofMillis(1500),
                Map.of("report", "localhost:" + server.getPort()));
        channels = new TestGrpcChannels(properties);
        gateway = new ActivityReportGateway(new BusinessGrpcClients(properties, channels.factory()));
    }

    @BeforeEach void authenticate() {
        endpoint.actor = null;
        endpoint.last = null;
        endpoint.failure = null;
        var principal = new BackofficePrincipal(EMPLOYEE, "reader@example.test", "Reader", Set.of("MANAGER"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @AfterAll static void close() throws Exception {
        channels.close();
        server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        tls.close();
    }

    @Test void sendsOnlyAuthenticatedEmployeeInMetadataAndBodyOverMtlsAndKeepsKyivDates() {
        var page = SELECTION.toBuilder().setSize(200).setPageToken("opaque").build();
        assertThat(gateway.read(page).getEvents()).isEqualTo(100);
        assertThat(endpoint.last).isEqualTo(page.toBuilder().setEmployeeId(EMPLOYEE.toString()).build());
        assertThat(endpoint.actor).isEqualTo(EMPLOYEE.toString());
        assertThat(gateway.export(SELECTION)).asString(java.nio.charset.StandardCharsets.UTF_8).isEqualTo("\uFEFFДата;Подія\r\n");
        assertThat(endpoint.last).isEqualTo(SELECTION.toBuilder().setEmployeeId(EMPLOYEE.toString()).build());
        assertThat(endpoint.actor).isEqualTo(EMPLOYEE.toString());
        assertThat(endpoint.timeout).isBetween(5000L, 15100L);
    }

    @Test void deniesUnboundedQueriesPagedExportsAndMissingPrincipalBeforeCallingOwner() {
        assertThatThrownBy(() -> gateway.read(ActivityReportRequest.getDefaultInstance()))
                .isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(400));
        assertThatThrownBy(() -> gateway.export(SELECTION.toBuilder().setSize(50).build()))
                .isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(400));
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> gateway.read(SELECTION))
                .isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(401));
        assertThat(endpoint.last).isNull();
    }

    @Test void reportLimitIsDistinctFromRateLimitingAndDoesNotExposeInternalDetails() {
        endpoint.failure = Status.RESOURCE_EXHAUSTED.withDescription("upstream private error");
        assertThatThrownBy(() -> gateway.export(SELECTION)).isInstanceOfSatisfying(BackofficeProblem.class, failure -> {
            assertThat(failure.httpStatus()).isEqualTo(413);
            assertThat(failure.code()).isEqualTo("REPORT_TOO_LARGE");
        });
    }

    private static final class Endpoint extends ActivityReportServiceGrpc.ActivityReportServiceImplBase {
        volatile String actor;
        volatile ActivityReportRequest last;
        volatile long timeout;
        volatile Status failure;

        @Override public void getActivityReport(ActivityReportRequest request, StreamObserver<ActivityReport> observer) {
            last = request;
            observer.onNext(ActivityReport.newBuilder().setEvents(100).build());
            observer.onCompleted();
        }

        @Override public void exportActivityCsv(ActivityReportRequest request, StreamObserver<ActivityCsv> observer) {
            last = request;
            if (failure != null) { observer.onError(failure.asRuntimeException()); return; }
            observer.onNext(ActivityCsv.newBuilder().setContent(ByteString.copyFromUtf8("\uFEFFДата;Подія\r\n")).build());
            observer.onCompleted();
        }
    }
}
