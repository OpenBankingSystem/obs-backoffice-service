package ua.obs.backoffice.infrastructure.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Network policy is deny-by-default; empty allowedCidrs permits no clients. */
@ConfigurationProperties(prefix = "backoffice.network")
public record NetworkProperties(List<String> allowedCidrs, List<String> trustedProxyCidrs) {
    public NetworkProperties {
        allowedCidrs = allowedCidrs == null ? List.of() : List.copyOf(allowedCidrs);
        trustedProxyCidrs = trustedProxyCidrs == null ? List.of() : List.copyOf(trustedProxyCidrs);
    }
}
