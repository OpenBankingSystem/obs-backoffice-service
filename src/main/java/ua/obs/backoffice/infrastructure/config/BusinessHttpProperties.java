package ua.obs.backoffice.infrastructure.config;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** HTTPS peers are separate from gRPC targets and can never use plaintext or a browser-provided host. */
@ConfigurationProperties("backoffice.http-services")
public record BusinessHttpProperties(Duration timeout, Map<String, String> endpoints) {
    public static final Set<String> SERVICES = Set.of("cards", "payroll");

    public BusinessHttpProperties {
        timeout = timeout == null ? Duration.ofMillis(1500) : timeout;
        endpoints = endpoints == null ? Map.of() : Map.copyOf(endpoints);
        if (timeout.isZero() || timeout.isNegative() || timeout.compareTo(Duration.ofSeconds(5)) > 0)
            throw new IllegalArgumentException("HTTP service timeout must be positive and at most five seconds");
        if (!SERVICES.containsAll(endpoints.keySet())) throw new IllegalArgumentException("Unknown HTTP service");
        for (String endpoint : endpoints.values()) {
            if (endpoint.isBlank()) continue;
            URI uri = URI.create(endpoint);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !(uri.getRawPath().isEmpty() || uri.getRawPath().equals("/")))
                throw new IllegalArgumentException("HTTP service endpoints must be HTTPS origins");
        }
    }
}
