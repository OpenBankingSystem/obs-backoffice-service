package ua.obs.backoffice.infrastructure.http;

import tools.jackson.core.type.TypeReference;
import io.grpc.util.AdvancedTlsX509KeyManager;
import io.grpc.util.AdvancedTlsX509TrustManager;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.config.BusinessHttpProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;

/** Only explicit internal paths are called. Cookies, bearer tokens and upstream error bodies never cross this boundary. */
@Component
public class BusinessHttpClients implements DisposableBean {
    private static final Logger LOG = LoggerFactory.getLogger(BusinessHttpClients.class);
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private final BusinessHttpProperties properties;
    private final ObjectMapper json;
    private final HttpClient client;
    private final ScheduledExecutorService reloader;

    public BusinessHttpClients(BusinessHttpProperties properties, BusinessServicesProperties tls, ObjectMapper json) {
        this.properties = properties;
        this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        if (properties.endpoints().values().stream().noneMatch(value -> !value.isBlank())) {
            client = null;
            reloader = null;
            return;
        }
        if (blank(tls.certificate()) || blank(tls.privateKey()) || blank(tls.ca()))
            throw new IllegalArgumentException("HTTP services require client mTLS certificate, private key and CA");
        try {
            var identity = new AdvancedTlsX509KeyManager();
            var trust = AdvancedTlsX509TrustManager.newBuilder()
                    .setVerification(AdvancedTlsX509TrustManager.Verification.CERTIFICATE_AND_HOST_NAME_VERIFICATION).build();
            Runnable reload = () -> {
                try {
                    identity.updateIdentityCredentials(new File(tls.certificate()), new File(tls.privateKey()));
                    trust.updateTrustCredentials(new File(tls.ca()));
                } catch (IOException | GeneralSecurityException failure) {
                    throw new IllegalStateException("Cannot load HTTP service mTLS credentials", failure);
                }
            };
            reload.run();
            var ssl = SSLContext.getInstance("TLS");
            ssl.init(new javax.net.ssl.KeyManager[]{identity}, new javax.net.ssl.TrustManager[]{trust}, null);
            client = HttpClient.newBuilder().sslContext(ssl).connectTimeout(properties.timeout())
                    .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build();
            reloader = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("http-mtls-reload").daemon().factory());
            reloader.scheduleWithFixedDelay(() -> {
                try { reload.run(); }
                catch (RuntimeException failure) { LOG.warn("Keeping previous HTTP mTLS credentials: reload failed"); }
            }, 1, 1, TimeUnit.MINUTES);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Invalid HTTP service mTLS configuration", failure);
        }
    }

    public <T> T get(String service, String path, Class<T> response) {
        return decode(exchange(service, "GET", path, null, null), response);
    }

    public <T> T get(String service, String path, TypeReference<T> response) {
        try { return json.readValue(exchange(service, "GET", path, null, null), response); }
        catch (BackofficeProblem failure) { throw failure; }
        catch (RuntimeException failure) { throw new BackofficeProblem(503, "INVALID_UPSTREAM_RESPONSE"); }
    }

    public <T> T write(String service, String method, String path, String key, Object body, Class<T> response) {
        String scopedKey = BusinessRequestContext.idempotencyKey(key);
        return decode(exchange(service, method, path, scopedKey, json.writeValueAsBytes(body)), response);
    }

    public <T> T write(String service, String method, String path, String key, Object body, TypeReference<T> response) {
        String scopedKey = BusinessRequestContext.idempotencyKey(key);
        try { return json.readValue(exchange(service, method, path, scopedKey, json.writeValueAsBytes(body)), response); }
        catch (BackofficeProblem failure) { throw failure; }
        catch (RuntimeException failure) { throw new BackofficeProblem(503, "INVALID_UPSTREAM_RESPONSE"); }
    }

    private <T> T decode(byte[] body, Class<T> response) {
        try { return json.readValue(body, response); }
        catch (RuntimeException failure) { throw new BackofficeProblem(503, "INVALID_UPSTREAM_RESPONSE"); }
    }

    private byte[] exchange(String service, String method, String path, String key, byte[] body) {
        String employee = BusinessRequestContext.employeeId().toString();
        String origin = properties.endpoints().get(service);
        if (client == null || blank(origin)) throw new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE");
        if (!path.startsWith("/internal/v1/clients/") || path.contains("..") || path.contains("#")
                || path.contains("\\") || !List.of("GET", "POST", "PUT", "PATCH").contains(method))
            throw new IllegalArgumentException("Invalid internal HTTP operation");
        String base = origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin;
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(properties.timeout())
                .header("Accept", "application/json").header("x-backoffice-employee-id", employee);
        if (key != null) request.header("Idempotency-Key", key);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        try {
            var response = client.send(request.build(), info -> new LimitedBody());
            int status = response.statusCode();
            if (status >= 200 && status < 300) return response.body();
            throw switch (status) {
                case 400, 422 -> new BackofficeProblem(status, "UPSTREAM_REJECTED");
                case 404 -> new BackofficeProblem(404, "NOT_FOUND");
                case 409 -> new BackofficeProblem(409, "UPSTREAM_CONFLICT");
                case 429 -> new BackofficeProblem(429, "UPSTREAM_RATE_LIMITED");
                case 504 -> new BackofficeProblem(504, "UPSTREAM_TIMEOUT");
                default -> new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE");
            };
        } catch (HttpTimeoutException failure) {
            throw new BackofficeProblem(504, "UPSTREAM_TIMEOUT");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE");
        } catch (IOException failure) {
            LOG.warn("HTTP dependency {} failed: {}", service, failure.getClass().getSimpleName());
            throw new BackofficeProblem(503, "UPSTREAM_UNAVAILABLE");
        }
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    @Override public void destroy() {
        if (reloader != null) reloader.shutdownNow();
        if (client != null) client.close();
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public void onSubscribe(Flow.Subscription subscription) { this.subscription = subscription; subscription.request(1); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer next : buffers) {
                if ((long) buffer.size() + next.remaining() > MAX_BYTES) {
                    subscription.cancel();
                    result.completeExceptionally(new IOException("HTTP response exceeds configured limit"));
                    return;
                }
                byte[] bytes = new byte[next.remaining()];
                next.get(bytes);
                buffer.writeBytes(bytes);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable failure) { result.completeExceptionally(failure); }
        @Override public void onComplete() { result.complete(buffer.toByteArray()); }
    }
}
