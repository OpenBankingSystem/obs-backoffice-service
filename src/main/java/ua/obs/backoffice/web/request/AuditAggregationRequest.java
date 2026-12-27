package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record AuditAggregationRequest(@NotNull @Valid AuditFilterRequest filter,
                                      @NotNull @Size(min = 1, max = 3) List<@NotNull GroupBy> groupBy,
                                      @Min(1) @Max(1000) Integer limit) {
    public enum GroupBy {
        AUDIT_GROUP_BY_OPERATION, AUDIT_GROUP_BY_ACTION, AUDIT_GROUP_BY_OUTCOME, AUDIT_GROUP_BY_SOURCE,
        AUDIT_GROUP_BY_CHANNEL, AUDIT_GROUP_BY_AUTH_METHOD, AUDIT_GROUP_BY_ACTOR, AUDIT_GROUP_BY_CLIENT,
        AUDIT_GROUP_BY_DAY, AUDIT_GROUP_BY_HOUR
    }
}
