package ua.obs.backoffice.web.response;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import ua.obs.backoffice.domain.entity.EmployeeProfile;

public record EmployeeResponse(UUID employeeId, String email, String displayName, Set<String> roles,
        boolean active, Instant observedAt) {
    public static EmployeeResponse from(EmployeeProfile profile) {
        return new EmployeeResponse(profile.employeeId(), profile.email(), profile.displayName(),
                profile.roles(), profile.active(), profile.observedAt());
    }
}
