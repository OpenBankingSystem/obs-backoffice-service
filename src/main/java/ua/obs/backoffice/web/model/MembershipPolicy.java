package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Roles and exact overrides of a corporate membership; mirrors {@code obs.access.v1.MembershipPolicy}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MembershipPolicy(List<String> roles, List<PermissionRule> overrides, Instant validFrom,
        Instant validUntil, String positionDisplayName) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PermissionRule(String featureCode, String action, String effect, String resourceType,
            String resourceId) {
    }
}
