package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import ua.obs.backoffice.web.model.CorporateRolePermission;

/** Full replacement of the role's permissions; an empty list removes every grant. */
public record CorporateRoleReplacementRequest(@NotNull @Min(1) Long expectedRevision,
        @NotNull List<@NotNull @Valid CorporateRolePermission> permissions) {
}
