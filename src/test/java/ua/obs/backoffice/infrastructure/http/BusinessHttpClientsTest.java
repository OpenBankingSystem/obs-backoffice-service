package ua.obs.backoffice.infrastructure.http;

import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessHttpProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.support.TestTlsMaterial;
import ua.obs.backoffice.web.model.CardModels;

class BusinessHttpClientsTest {
    static TestTlsMaterial tls;
    static HttpsServer server;
    static final UUID EMPLOYEE = UUID.randomUUID();
    static final AtomicReference<Captured> captured = new AtomicReference<>();
    static final AtomicReference<Integer> status = new AtomicReference<>(200);
    record Captured(String actor, String key, String authorization, String cookie, String peer, String body) { }
    record Value(long revision) { }

    @BeforeAll static void start() throws Exception {
        tls = new TestTlsMaterial();
        server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        SSLContext ssl = serverContext();
        server.setHttpsConfigurator(new HttpsConfigurator(ssl) {
            @Override public void configure(HttpsParameters parameters) {
                var config = ssl.getDefaultSSLParameters();
                config.setNeedClientAuth(true);
                parameters.setSSLParameters(config);
            }
        });
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/internal/v1/clients/", exchange -> {
            var headers = exchange.getRequestHeaders();
            var peer = ((com.sun.net.httpserver.HttpsExchange) exchange).getSSLSession().getPeerPrincipal().getName();
            captured.set(new Captured(headers.getFirst("x-backoffice-employee-id"), headers.getFirst("Idempotency-Key"),
                    headers.getFirst("Authorization"), headers.getFirst("Cookie"), peer,
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            if (exchange.getRequestURI().getPath().endsWith("/slow")) {
                try { Thread.sleep(1500); } catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            }
            byte[] body = "{\"revision\":9007199254740993,\"secret\":\"owner-only\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Location", "https://example.invalid/");
            exchange.sendResponseHeaders(status.get(), body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
    }
    @AfterAll static void stop() throws Exception { server.stop(0); tls.close(); }
    @BeforeEach void actor() {
        status.set(200);
        var principal = new BackofficePrincipal(EMPLOYEE, "employee@example.test", "Employee", Set.of("ADMIN"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, "browser-secret", List.of()));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void requiresRealMtlsAndScopesIdempotencyToVerifiedEmployeeWithoutForwardingBrowserCredentials() {
        var json = JsonMapper.builder().build();
        try (var close = new ClientClose(client(tls, Duration.ofSeconds(3)))) {
            var response = close.client.write("cards", "POST", path(), "same-key", new CardModels.Change(9007199254740993L,
                    CardModels.Action.SUSPEND, null, null, null, null), Value.class);
            assertThat(response.revision()).isEqualTo(9007199254740993L);
            assertThat(json.writeValueAsString(response)).doesNotContain("owner-only", "secret");
            assertThat(captured.get().actor()).isEqualTo(EMPLOYEE.toString());
            assertThat(captured.get().key()).isEqualTo(BusinessRequestContext.idempotencyKey("same-key"));
            assertThat(captured.get().authorization()).isNull();
            assertThat(captured.get().cookie()).isNull();
            assertThat(captured.get().peer()).contains("client");
            assertThat(captured.get().body()).contains("\"expectedRevision\":\"9007199254740993\"");
        }
    }

    @Test void sanitizesDependencyRefusalsAndNeverFollowsRedirects() {
        try (var close = new ClientClose(client(tls, Duration.ofSeconds(3)))) {
            for (int upstream : List.of(302, 401, 403, 500)) {
                status.set(upstream);
                assertThatThrownBy(() -> close.client.get("cards", path(), Value.class)).isInstanceOfSatisfying(BackofficeProblem.class,
                        failure -> { assertThat(failure.httpStatus()).isEqualTo(503); assertThat(failure.code()).isEqualTo("UPSTREAM_UNAVAILABLE"); });
            }
            status.set(409);
            assertThatThrownBy(() -> close.client.get("cards", path(), Value.class)).isInstanceOfSatisfying(BackofficeProblem.class,
                    failure -> assertThat(failure.httpStatus()).isEqualTo(409));
        }
    }

    @Test void rejectsUntrustedPeerAndTimesOutStalledResponse() throws Exception {
        try (var otherCa = new TestTlsMaterial(); var close = new ClientClose(client(otherCa, Duration.ofSeconds(3)))) {
            assertThatThrownBy(() -> close.client.get("cards", path(), Value.class)).isInstanceOfSatisfying(BackofficeProblem.class,
                    failure -> assertThat(failure.httpStatus()).isEqualTo(503));
        }
        try (var close = new ClientClose(client(tls, Duration.ofMillis(500)))) {
            assertThatThrownBy(() -> close.client.get("cards", path() + "/slow", Value.class)).isInstanceOfSatisfying(BackofficeProblem.class,
                    failure -> assertThat(failure.httpStatus()).isEqualTo(504));
        }
    }

    @Test void blankPeerIsUnavailableAndPlaintextOrRedirectableOriginsAreRejected() {
        var tlsProperties = new BusinessServicesProperties(null, null, null, null, Map.of());
        try (var close = new ClientClose(new BusinessHttpClients(new BusinessHttpProperties(null, Map.of()), tlsProperties, JsonMapper.builder().build()))) {
            assertThatThrownBy(() -> close.client.get("cards", path(), Value.class)).isInstanceOfSatisfying(BackofficeProblem.class,
                    failure -> assertThat(failure.httpStatus()).isEqualTo(503));
        }
        for (String uri : List.of("http://localhost:8080", "https://user:password@localhost", "https://localhost/base", "https://localhost?target=elsewhere"))
            assertThatThrownBy(() -> new BusinessHttpProperties(null, Map.of("cards", uri))).isInstanceOf(IllegalArgumentException.class);
    }

    private static String path() { return "/internal/v1/clients/019d0100-0000-7000-8000-000000000001/cards"; }
    private static BusinessHttpClients client(TestTlsMaterial material, Duration timeout) {
        return new BusinessHttpClients(new BusinessHttpProperties(timeout, Map.of("cards", "https://localhost:" + server.getAddress().getPort())),
                new BusinessServicesProperties(material.clientCertificate().toString(), material.clientPrivateKey().toString(), material.ca().toString(), null, Map.of()),
                JsonMapper.builder().build());
    }
    private record ClientClose(BusinessHttpClients client) implements AutoCloseable { @Override public void close() { client.destroy(); } }
    private static SSLContext serverContext() throws Exception {
        var certificates = CertificateFactory.getInstance("X.509");
        java.security.cert.Certificate serverCert;
        java.security.cert.Certificate authority;
        try (var input = Files.newInputStream(tls.serverCertificate())) { serverCert = certificates.generateCertificate(input); }
        try (var input = Files.newInputStream(tls.ca())) { authority = certificates.generateCertificate(input); }
        String pem = Files.readString(tls.serverPrivateKey()).replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", "");
        var key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
        var identity = KeyStore.getInstance("PKCS12"); identity.load(null, null);
        identity.setKeyEntry("server", key, new char[0], new java.security.cert.Certificate[]{serverCert, authority});
        var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()); keys.init(identity, new char[0]);
        var ca = KeyStore.getInstance("PKCS12"); ca.load(null, null); ca.setCertificateEntry("ca", authority);
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); trust.init(ca);
        var ssl = SSLContext.getInstance("TLS"); ssl.init(keys.getKeyManagers(), trust.getTrustManagers(), null); return ssl;
    }
}
