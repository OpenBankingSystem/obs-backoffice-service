package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PermissionRequest(@NotBlank @Size(max = 100) String code, @NotBlank @Size(max = 100) String audience,
                                @NotBlank @Size(max = 500) String description) {
}
