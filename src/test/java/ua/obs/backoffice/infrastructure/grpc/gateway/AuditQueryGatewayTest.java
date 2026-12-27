package ua.obs.backoffice.infrastructure.grpc.gateway;

import static org.assertj.core.api.Assertions.*;

import com.google.protobuf.Timestamp;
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
import ua.obs.audit.api.v1.*;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;

class AuditQueryGatewayTest {
    private static final UUID EMPLOYEE = UUID.fromString("2ead3775-1dde-4385-882b-5c79f0205c44");
    private static final UUID CLIENT = UUID.fromString("01991df1-1000-7000-8000-000000000003");
    private static final AtomicReference<String> METADATA_ACTOR = new AtomicReference<>();
    static TestTlsMaterial tls;
    static Server server;
    static TestGrpcChannels channels;
    static Endpoint endpoint;
    static AuditQueryGateway gateway;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial(); endpoint = new Endpoint();
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(new ServerInterceptor() {
                    @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call, Metadata metadata, ServerCallHandler<Q, A> next) {
                        assertThat(call.getAttributes().get(Grpc.TRANSPORT_ATTR_SSL_SESSION)).isNotNull();
                        assertThat(Context.current().getDeadline()).isNotNull();
                        METADATA_ACTOR.set(metadata.get(Metadata.Key.of("x-backoffice-employee-id", Metadata.ASCII_STRING_MARSHALLER)));
                        return next.startCall(call, metadata);
                    }
                }).addService(endpoint).build().start();
        var properties = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(), tls.ca().toString(),
                Duration.ofSeconds(2), Map.of("audit", "localhost:" + server.getPort()));
        channels = new TestGrpcChannels(properties);
        gateway = new AuditQueryGateway(new BusinessGrpcClients(properties, channels.factory()));
    }
    @BeforeEach void authenticate() {
        endpoint.search = null; endpoint.aggregate = null; endpoint.failure = null; METADATA_ACTOR.set(null);
        var principal = new BackofficePrincipal(EMPLOYEE, "reader@example.test", "Reader", Set.of("REGULATOR"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @AfterAll static void close() throws Exception { channels.close(); server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); tls.close(); }

    @Test void sendsVerifiedEmployeeFullFilterAndBoundedQueriesOverMtlsWithoutDiscardingTimePrecision() {
        var filter = filter().toBuilder().setClientId(CLIENT.toString()).setActorType(AuditActorType.AUDIT_ACTOR_TYPE_EMPLOYEE)
                .setActorId(EMPLOYEE.toString()).addOperations(AuditOperation.AUDIT_OPERATION_LOGIN).addActions("EMPLOYEE_LOGIN")
                .addSources("obs-backoffice-auth-service").addOutcomes(AuditOutcome.AUDIT_OUTCOME_DENIED)
                .addChannels(AuditChannel.AUDIT_CHANNEL_BACKOFFICE).setResourceType("SESSION").setResourceId("opaque-id")
                .setSessionId("session-1").setIpAddress("192.0.2.10").build();
        var page = gateway.search(filter, 200, "opaque_page_token");
        assertThat(endpoint.search.getEmployeeId()).isEqualTo(EMPLOYEE.toString());
        assertThat(METADATA_ACTOR.get()).isEqualTo(EMPLOYEE.toString());
        assertThat(endpoint.search.getFilter()).isEqualTo(filter);
        assertThat(endpoint.search.getFilter().getOccurredFrom().getNanos()).isEqualTo(123_456_789);
        assertThat(endpoint.search.getSize()).isEqualTo(200);
        assertThat(endpoint.search.getPageToken()).isEqualTo("opaque_page_token");
        assertThat(page.getTier()).isEqualTo(AuditStorageTier.AUDIT_STORAGE_TIER_HOT);
        var aggregate = gateway.aggregate(filter, List.of(AuditGroupBy.AUDIT_GROUP_BY_DAY, AuditGroupBy.AUDIT_GROUP_BY_OUTCOME), 1000);
        assertThat(endpoint.aggregate.getEmployeeId()).isEqualTo(EMPLOYEE.toString());
        assertThat(endpoint.aggregate.getFilter()).isEqualTo(filter);
        assertThat(endpoint.aggregate.getGroupByList()).containsExactly(AuditGroupBy.AUDIT_GROUP_BY_DAY, AuditGroupBy.AUDIT_GROUP_BY_OUTCOME);
        assertThat(endpoint.aggregate.getLimit()).isEqualTo(1000);
        assertThat(aggregate.getBuckets(0).getEvents()).isEqualTo(9007199254740993L);
        gateway.search(filter, null, null);
        assertThat(endpoint.search.getSize()).isEqualTo(50); assertThat(endpoint.search.hasPageToken()).isFalse();
        gateway.aggregate(filter, List.of(AuditGroupBy.AUDIT_GROUP_BY_SOURCE), null);
        assertThat(endpoint.aggregate.getLimit()).isEqualTo(100);
    }

    @Test void rejectsUnboundedInvalidQueriesBeforeUpstreamAndRequiresVerifiedPrincipal() {
        var valid = filter();
        var from = valid.getOccurredFrom();
        for (Runnable invalid : List.<Runnable>of(
                () -> gateway.search(AuditFilter.getDefaultInstance(), 50, null),
                () -> gateway.search(valid.toBuilder().setOccurredTo(from).build(), 50, null),
                () -> gateway.search(valid.toBuilder().setOccurredTo(timestamp(Instant.parse("2026-12-01T00:00:00Z"))).build(), 50, null),
                () -> gateway.search(valid.toBuilder().setClientId(CLIENT.toString()).setOccurredTo(timestamp(Instant.parse("2027-12-01T00:00:00Z"))).build(), 50, null),
                () -> gateway.search(valid.toBuilder().addOperations(AuditOperation.AUDIT_OPERATION_UNSPECIFIED).build(), 50, null),
                () -> gateway.search(valid.toBuilder().setActorType(AuditActorType.AUDIT_ACTOR_TYPE_WORKLOAD).setActorId(EMPLOYEE.toString()).build(), 50, null),
                () -> gateway.search(valid.toBuilder().setClientId("spoof").build(), 50, null),
                () -> gateway.search(valid.toBuilder().setIpAddress("localhost").build(), 50, null),
                () -> gateway.search(valid.toBuilder().addActions("private free text").build(), 50, null),
                () -> gateway.search(valid.toBuilder().setResourceId("spaces forbidden").build(), 50, null),
                () -> gateway.search(valid, 201, null), () -> gateway.search(valid, 50, "../malformed"),
                () -> gateway.aggregate(valid, List.of(), 100),
                () -> gateway.aggregate(valid, List.of(AuditGroupBy.AUDIT_GROUP_BY_DAY, AuditGroupBy.AUDIT_GROUP_BY_DAY), 100),
                () -> gateway.aggregate(valid, List.of(AuditGroupBy.AUDIT_GROUP_BY_UNSPECIFIED), 100),
                () -> gateway.aggregate(valid, List.of(AuditGroupBy.AUDIT_GROUP_BY_DAY), 1001)))
            assertThatThrownBy(invalid::run).isInstanceOfSatisfying(BackofficeProblem.class, failure -> assertThat(failure.httpStatus()).isEqualTo(400));
        assertThat(endpoint.search).isNull(); assertThat(endpoint.aggregate).isNull();
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> gateway.search(valid, 50, null)).isInstanceOfSatisfying(BackofficeProblem.class,
                failure -> assertThat(failure.httpStatus()).isEqualTo(401));
        assertThat(endpoint.search).isNull();
    }

    @Test void sanitizesOwnerFailuresAndPreservesRequestErrorAndAvailabilityMeaning() {
        endpoint.failure = Status.INVALID_ARGUMENT.withDescription("private warehouse filter");
        assertThatThrownBy(() -> gateway.search(filter(), 50, null)).isInstanceOfSatisfying(BackofficeProblem.class,
                failure -> { assertThat(failure.httpStatus()).isEqualTo(400); assertThat(failure.code()).isEqualTo("UPSTREAM_INVALID_REQUEST"); });
        endpoint.failure = Status.UNAVAILABLE.withDescription("private ClickHouse password");
        assertThatThrownBy(() -> gateway.aggregate(filter(), List.of(AuditGroupBy.AUDIT_GROUP_BY_DAY), 100)).isInstanceOfSatisfying(BackofficeProblem.class,
                failure -> { assertThat(failure.httpStatus()).isEqualTo(503); assertThat(failure.code()).isEqualTo("UPSTREAM_UNAVAILABLE"); });
    }

    private static AuditFilter filter() {
        return AuditFilter.newBuilder().setOccurredFrom(timestamp(Instant.parse("2026-10-01T00:00:00.123456789Z")))
                .setOccurredTo(timestamp(Instant.parse("2026-10-10T00:00:00Z"))).build();
    }
    private static Timestamp timestamp(Instant value) { return Timestamp.newBuilder().setSeconds(value.getEpochSecond()).setNanos(value.getNano()).build(); }

    static class Endpoint extends AuditBackofficeServiceGrpc.AuditBackofficeServiceImplBase {
        volatile SearchAuditEventsRequest search;
        volatile AggregateAuditEventsRequest aggregate;
        volatile Status failure;
        @Override public void searchEvents(SearchAuditEventsRequest request, StreamObserver<AuditEventPage> observer) {
            search = request; respond(observer, AuditEventPage.newBuilder().setTier(AuditStorageTier.AUDIT_STORAGE_TIER_HOT).build());
        }
        @Override public void aggregateEvents(AggregateAuditEventsRequest request, StreamObserver<AuditAggregation> observer) {
            aggregate = request; respond(observer, AuditAggregation.newBuilder().setTier(AuditStorageTier.AUDIT_STORAGE_TIER_COLD)
                    .addBuckets(AuditAggregateBucket.newBuilder().setEvents(9007199254740993L)).build());
        }
        private <T> void respond(StreamObserver<T> observer, T value) {
            if (failure != null) { observer.onError(failure.asRuntimeException()); return; }
            observer.onNext(value); observer.onCompleted();
        }
    }
}
