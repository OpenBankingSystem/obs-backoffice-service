package ua.obs.backoffice.web.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** An exact feature/action pair from the Corporate Access permission catalogue. */
public record CorporateRolePermission(
        @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,99}") String featureCode,
        @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,31}") String action) {
}
