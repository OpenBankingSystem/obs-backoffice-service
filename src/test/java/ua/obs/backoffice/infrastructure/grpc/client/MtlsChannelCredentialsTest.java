package ua.obs.backoffice.infrastructure.grpc.client;

import static org.assertj.core.api.Assertions.*;

import io.grpc.*;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import io.netty.handler.ssl.ClientAuth;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.corporate.api.v1.CorporateClient;
import ua.obs.corporate.api.v1.CorporateClientServiceGrpc;
import ua.obs.corporate.api.v1.ReadClientRequest;

class MtlsChannelCredentialsTest {
    static final AuthDependencyProperties NO_AUTH = new AuthDependencyProperties(null, null, null, null, null, null);
    TestTlsMaterial tls;
    Server server;
    final AtomicReference<String> peer = new AtomicReference<>();

    @BeforeEach void start() throws Exception {
        tls = new TestTlsMaterial();
        server = NettyServerBuilder.forPort(0).sslContext(GrpcSslContexts.forServer(tls.serverCertificate().toFile(), tls.serverPrivateKey().toFile())
                        .trustManager(tls.ca().toFile()).clientAuth(ClientAuth.REQUIRE).build())
                .intercept(new ServerInterceptor() {
                    @Override public <Q, A> ServerCall.Listener<Q> interceptCall(ServerCall<Q, A> call, Metadata metadata, ServerCallHandler<Q, A> next) {
                        try {
                            var certificate = (X509Certificate) call.getAttributes().get(Grpc.TRANSPORT_ATTR_SSL_SESSION).getPeerCertificates()[0];
                            peer.set(certificate.getSubjectX500Principal().getName());
                        } catch (Exception failure) { throw new IllegalStateException(failure); }
                        return next.startCall(call, metadata);
                    }
                })
                .addService(new CorporateClientServiceGrpc.CorporateClientServiceImplBase() {
                    @Override public void readClient(ReadClientRequest request, StreamObserver<CorporateClient> observer) {
                        observer.onNext(CorporateClient.getDefaultInstance()); observer.onCompleted();
                    }
                }).build().start();
    }
    @AfterEach void stop() throws Exception { server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS); tls.close(); }

    @Test void rotatedClientCertificateIsUsedForNewConnectionsWithoutRestart() throws Exception {
        String target = "localhost:" + server.getPort();
        var credentials = new MtlsChannelCredentials(NO_AUTH, business(target), Duration.ofMillis(100));
        var channel = Grpc.newChannelBuilder(target, credentials.getChannelCredentials(target)).build();
        try {
            read(channel);
            assertThat(peer.get()).isEqualTo("CN=client");
            Files.copy(tls.deniedClientCertificate(), tls.clientCertificate(), StandardCopyOption.REPLACE_EXISTING);
            Files.copy(tls.deniedClientPrivateKey(), tls.clientPrivateKey(), StandardCopyOption.REPLACE_EXISTING);
            var later = FileTime.from(Instant.now().plusSeconds(5));
            Files.setLastModifiedTime(tls.clientCertificate(), later);
            Files.setLastModifiedTime(tls.clientPrivateKey(), later);
            long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            do {
                // Only a new TLS handshake can present the rotated certificate.
                channel.enterIdle();
                read(channel);
            } while (!"CN=denied-client".equals(peer.get()) && System.nanoTime() < deadline);
            assertThat(peer.get()).isEqualTo("CN=denied-client");
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            credentials.destroy();
        }
    }

    @Test void unknownTargetsNeverFallBackToPlaintextOrAnotherIdentity() {
        String target = "localhost:" + server.getPort();
        var credentials = new MtlsChannelCredentials(NO_AUTH, business(target));
        try {
            assertThatThrownBy(() -> credentials.getChannelCredentials("other-host:443")).isInstanceOf(IllegalStateException.class);
        } finally { credentials.destroy(); }
        var auth = new AuthDependencyProperties(target, tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), null, null);
        assertThatThrownBy(() -> new MtlsChannelCredentials(auth, business(target))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different endpoints");
    }

    @Test void unreadableMaterialFailsAtStartup() {
        var broken = new BusinessServicesProperties(tls.clientCertificate().toString(), tls.ca().toString(), tls.ca().toString(),
                null, Map.of("corporate", "localhost:1"));
        assertThatThrownBy(() -> new MtlsChannelCredentials(NO_AUTH, broken))
                .isInstanceOf(IllegalStateException.class).hasMessage("Invalid business service mTLS configuration");
        assertThatThrownBy(() -> new BusinessServicesProperties("c", "k", "ca", null, Map.of("corporate", "corporate-service")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("host:port");
    }

    private BusinessServicesProperties business(String target) {
        return new BusinessServicesProperties(tls.clientCertificate().toString(), tls.clientPrivateKey().toString(),
                tls.ca().toString(), null, Map.of("corporate", target));
    }

    private static void read(ManagedChannel channel) {
        CorporateClientServiceGrpc.newBlockingStub(channel).withDeadlineAfter(3, TimeUnit.SECONDS)
                .readClient(ReadClientRequest.getDefaultInstance());
    }
}
