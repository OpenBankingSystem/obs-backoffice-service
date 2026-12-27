package ua.obs.backoffice.web.response;

import java.time.Instant;
import ua.obs.backoffice.domain.entity.Permission;

public record PermissionResponse(String code, String audience, String description, Instant createdAt) {
    public static PermissionResponse from(Permission permission) {
        return new PermissionResponse(permission.code(), permission.audience(), permission.description(),
                permission.createdAt());
    }
}
