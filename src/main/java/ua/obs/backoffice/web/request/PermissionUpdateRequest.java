package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.Size;

public record PermissionUpdateRequest(@Size(max = 100) String audience, @Size(max = 500) String description) {
}
