package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import ua.obs.backoffice.web.model.CorporateRolePermission;

/** Company scope and idempotency are supplied by the HTTP boundary. */
public record CorporateRoleCreateRequest(
        @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,63}") String name,
        @NotNull List<@NotNull @Valid CorporateRolePermission> permissions) {
}
