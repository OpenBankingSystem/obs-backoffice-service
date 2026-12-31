package ua.obs.backoffice.infrastructure.config;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("backoffice.services")
public record BusinessServicesProperties(String certificate, String privateKey, String ca,
                                         Duration timeout, Map<String, String> endpoints) {
    public static final Set<String> SERVICES = Set.of("corporate", "account", "identity", "profiles", "access", "payment", "fraud", "audit", "report", "onboarding", "compliance", "template", "acquiring", "ticket", "notification", "matrix");

    public BusinessServicesProperties {
        endpoints = endpoints == null ? Map.of() : Map.copyOf(endpoints);
        timeout = timeout == null ? Duration.ofMillis(1500) : timeout;
        if (!SERVICES.containsAll(endpoints.keySet())) throw new IllegalArgumentException("Unknown business service");
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(5)) > 0)
            throw new IllegalArgumentException("Business service timeout must be positive and at most five seconds");
        if (endpoints.values().stream().anyMatch(endpoint -> !endpoint.isBlank())
                && (blank(certificate) || blank(privateKey) || blank(ca)))
            throw new IllegalArgumentException("Business services require client mTLS certificate, private key and CA");
        // Spring gRPC treats a target without ':' as a channel name and silently falls back to localhost:9090.
        if (endpoints.values().stream().anyMatch(endpoint -> !endpoint.isBlank() && !endpoint.contains(":")))
            throw new IllegalArgumentException("Business service endpoints must be host:port or a resolver URI such as dns:///host:port");
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
