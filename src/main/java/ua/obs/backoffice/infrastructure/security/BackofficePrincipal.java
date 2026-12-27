package ua.obs.backoffice.infrastructure.security;

import java.security.Principal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record BackofficePrincipal(UUID employeeId, String email, String displayName, Set<String> roles,
                                  Instant mfaVerifiedAt, String clientIp, UUID sessionId) implements Principal {
    public BackofficePrincipal(UUID employeeId, String email, String displayName, Set<String> roles,
                               Instant mfaVerifiedAt, String clientIp) {
        this(employeeId, email, displayName, roles, mfaVerifiedAt, clientIp, null);
    }
    public BackofficePrincipal {
        roles = Set.copyOf(roles);
    }

    @Override
    public String getName() {
        return employeeId.toString();
    }
}
