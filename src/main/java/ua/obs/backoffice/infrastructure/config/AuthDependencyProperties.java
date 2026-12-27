package ua.obs.backoffice.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("backoffice.auth")
public record AuthDependencyProperties(String endpoint, String certificate, String privateKey, String ca,
                                        String audience, Duration timeout) {
    public AuthDependencyProperties {
        audience = audience == null || audience.isBlank() ? "obs-backoffice-api" : audience;
        timeout = timeout == null ? Duration.ofMillis(1500) : timeout;
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(5)) > 0)
            throw new IllegalArgumentException("Auth timeout must be positive and at most 5 seconds");
        if (endpoint != null && !endpoint.isBlank() && (blank(certificate) || blank(privateKey) || blank(ca)))
            throw new IllegalArgumentException("Auth requires client mTLS certificate, private key, and CA");
        // Spring gRPC treats a target without ':' as a channel name and silently falls back to localhost:9090.
        if (endpoint != null && !endpoint.isBlank() && !endpoint.contains(":"))
            throw new IllegalArgumentException("Auth endpoint must be host:port or a resolver URI such as dns:///host:port");
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
