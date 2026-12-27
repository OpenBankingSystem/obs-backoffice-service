package ua.obs.backoffice.infrastructure.grpc.client;

import static org.assertj.core.api.Assertions.assertThat;

import io.grpc.Server;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.netty.handler.ssl.ClientAuth;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.grpc.client.autoconfigure.CompositeChannelFactoryAutoConfiguration;
import org.springframework.boot.grpc.client.autoconfigure.GrpcClientAutoConfiguration;
import org.springframework.boot.grpc.client.autoconfigure.GrpcClientObservationAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.corporate.api.v1.CorporateClient;
import ua.obs.corporate.api.v1.CorporateClientServiceGrpc;
import ua.obs.corporate.api.v1.ReadClientRequest;

/** Upstream channels are built by Spring gRPC, so its global interceptors (tracing and metrics) apply. */
class GrpcChannelWiringTest {
    static TestTlsMaterial tls;
    static Server server;

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial();
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                        .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .addService(new CorporateClientServiceGrpc.CorporateClientServiceImplBase() {
                    @Override public void readClient(ReadClientRequest request, StreamObserver<CorporateClient> observer) {
                        observer.onNext(CorporateClient.getDefaultInstance()); observer.onCompleted();
                    }
                }).build().start();
    }
    @AfterAll static void stop() throws Exception { server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); tls.close(); }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void businessCallsAreObservedThroughSpringGrpcGlobalInterceptors() {
        var observed = new CopyOnWriteArrayList<String>();
        var business = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), null, Map.of("corporate", "localhost:" + server.getPort()));
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(GrpcClientAutoConfiguration.class,
                        GrpcClientObservationAutoConfiguration.class, CompositeChannelFactoryAutoConfiguration.class))
                .withBean(ObservationRegistry.class, () -> recording(observed))
                .withBean(AuthDependencyProperties.class, () -> new AuthDependencyProperties(null, null, null, null, null, null))
                .withBean(BusinessServicesProperties.class, () -> business)
                .withBean(MtlsChannelCredentials.class)
                .withBean(BusinessGrpcClients.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var principal = new BackofficePrincipal(UUID.randomUUID(), "employee@example.test", "Employee", Set.of("ADMIN"),
                            Instant.now(), "127.0.0.1");
                    SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
                    context.getBean(BusinessGrpcClients.class).invoke("corporate",
                            channel -> CorporateClientServiceGrpc.newBlockingStub(channel).readClient(ReadClientRequest.getDefaultInstance()));
                    assertThat(observed).contains("grpc.client obs.corporate.v1.CorporateClientService/ReadClient");
                });
    }

    private static ObservationRegistry recording(List<String> observed) {
        var registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override public boolean supportsContext(Observation.Context context) { return true; }
            @Override public void onStop(Observation.Context context) { observed.add(context.getName() + " " + context.getContextualName()); }
        });
        return registry;
    }
}
