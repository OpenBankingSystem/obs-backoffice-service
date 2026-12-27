package ua.obs.backoffice;

import static org.assertj.core.api.Assertions.assertThat;

import io.grpc.Server;
import io.grpc.Status;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.netty.handler.ssl.ClientAuth;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateManagement;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.corporate.api.v1.CorporateClient;
import ua.obs.corporate.api.v1.CorporateClientServiceGrpc;
import ua.obs.corporate.api.v1.ReadClientRequest;

/** The application context wires upstream channels through Spring gRPC: mTLS, retries and observations. */
@SpringBootTest
class UpstreamGrpcIntegrationTest {
    static final UUID COMPANY = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18-alpine");
    static final List<String> OBSERVED = new CopyOnWriteArrayList<>();
    static final AtomicInteger UNAVAILABLE_READS = new AtomicInteger();
    static final AtomicInteger READS = new AtomicInteger();
    static final List<ua.obs.antifraud.api.v1.PlaceBlockRequest> PLACED = new CopyOnWriteArrayList<>();
    static final TestTlsMaterial TLS;
    static final Server CORPORATE;
    static {
        try {
            DB.start();
            TLS = new TestTlsMaterial();
            CORPORATE = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(TLS.serverCertificate().toFile(),
                            TLS.serverPrivateKey().toFile()).trustManager(TLS.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                    .addService(new CorporateClientServiceGrpc.CorporateClientServiceImplBase() {
                        @Override public void readClient(ReadClientRequest request, StreamObserver<CorporateClient> observer) {
                            READS.incrementAndGet();
                            if (UNAVAILABLE_READS.getAndDecrement() > 0) {
                                observer.onError(Status.UNAVAILABLE.asRuntimeException());
                                return;
                            }
                            observer.onNext(CorporateClient.newBuilder().setClientId(request.getClientId()).build());
                            observer.onCompleted();
                        }
                    }).addService(new ua.obs.antifraud.api.v1.RiskControlServiceGrpc.RiskControlServiceImplBase() {
                        @Override public void placeBlock(ua.obs.antifraud.api.v1.PlaceBlockRequest request,
                                StreamObserver<ua.obs.antifraud.api.v1.RiskBlock> observer) {
                            PLACED.add(request);
                            observer.onNext(ua.obs.antifraud.api.v1.RiskBlock.newBuilder().setBlockId(UUID.randomUUID().toString())
                                    .setUserId(request.getUserId()).build());
                            observer.onCompleted();
                        }
                        @Override public void resolvePaymentReview(ua.obs.antifraud.api.v1.ResolvePaymentReviewRequest request,
                                StreamObserver<ua.obs.antifraud.api.v1.PaymentReview> observer) {
                            observer.onError(Status.FAILED_PRECONDITION.asRuntimeException());
                        }
                    }).build().start();
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }

    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DB::getJdbcUrl);
        properties.add("spring.datasource.username", DB::getUsername);
        properties.add("spring.datasource.password", DB::getPassword);
        properties.add("backoffice.services.certificate", () -> TLS.clientCertificate().toString());
        properties.add("backoffice.services.private-key", () -> TLS.clientPrivateKey().toString());
        properties.add("backoffice.services.ca", () -> TLS.ca().toString());
        properties.add("backoffice.services.endpoints.corporate", () -> "localhost:" + CORPORATE.getPort());
        properties.add("backoffice.services.endpoints.fraud", () -> "localhost:" + CORPORATE.getPort());
        properties.add("management.otlp.metrics.export.enabled", () -> false);
        properties.add("management.tracing.export.otlp.enabled", () -> false);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Observations {
        @Bean ObservationHandler<Observation.Context> recordingObservationHandler() {
            return new ObservationHandler<>() {
                @Override public boolean supportsContext(Observation.Context context) { return true; }
                @Override public void onStop(Observation.Context context) { OBSERVED.add(context.getName() + " " + context.getContextualName()); }
            };
        }
    }

    @Autowired CorporateManagement corporate;
    @Autowired ua.obs.backoffice.infrastructure.grpc.gateway.FraudControlGateway fraud;

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @AfterAll static void stop() throws Exception {
        CORPORATE.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        TLS.close();
        DB.stop();
    }

    @Test void upstreamCallsAreRetriedObservedAndMutuallyAuthenticated() {
        var principal = new BackofficePrincipal(UUID.randomUUID(), "employee@example.test", "Employee", Set.of("ADMIN"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        UNAVAILABLE_READS.set(1);
        assertThat(corporate.read(COMPANY).getClientId()).isEqualTo(COMPANY.toString());
        assertThat(READS.get()).isEqualTo(2);
        assertThat(OBSERVED).contains("grpc.client obs.corporate.v1.CorporateClientService/ReadClient");
    }

    @Test void fraudControlsCarryTheEmployeeAndAnEmployeeScopedKeyAndMapClosedReviewsToConflicts() {
        var employee = UUID.randomUUID();
        var principal = new BackofficePrincipal(employee, "analyst@example.test", "Analyst", Set.of("SECURITY"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        var user = "01900000-0000-7000-8000-000000000001";
        fraud.placeBlock("block-1", ua.obs.antifraud.api.v1.PlaceBlockRequest.newBuilder().setUserId(user)
                .setEffect(ua.obs.antifraud.api.v1.BlockEffect.BLOCK_EFFECT_DENY).setCaseReference("FRAUD-1").build());
        assertThat(PLACED).singleElement().satisfies(request -> {
            assertThat(request.getEmployeeId()).isEqualTo(employee.toString());
            assertThat(request.getIdempotencyKey()).startsWith("backoffice:").doesNotContain("block-1");
            assertThat(request.getUserId()).isEqualTo(user);
        });
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> fraud.resolveReview(UUID.randomUUID(),
                ua.obs.antifraud.api.v1.ReviewOutcome.REVIEW_OUTCOME_REJECT, ua.obs.antifraud.api.v1.AssessmentLabel.ASSESSMENT_LABEL_CONFIRMED_FRAUD,
                "R-1")).isInstanceOfSatisfying(ua.obs.backoffice.domain.exception.BackofficeProblem.class,
                problem -> assertThat(problem.httpStatus()).isEqualTo(409));
    }
}
