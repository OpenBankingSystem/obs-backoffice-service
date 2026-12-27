package ua.obs.backoffice.domain.model;

import java.util.Set;
import java.util.UUID;

/** An authoritative identity from obs-backoffice-auth, never a locally registered account. */
public record EmployeeIdentity(UUID employeeId, String email, String displayName, Set<String> roles, boolean active) {
    public EmployeeIdentity {
        roles = Set.copyOf(roles);
    }
}
