package ua.obs.backoffice.web.response;

import java.time.Instant;
import java.util.UUID;
import ua.obs.backoffice.application.service.EmployeePermissionAssignment.GrantedPermissionView;

public record EmployeePermissionResponse(String code, String audience, String description, Instant grantedAt,
        UUID grantedBy) {
    public static EmployeePermissionResponse from(GrantedPermissionView view) {
        return new EmployeePermissionResponse(view.code(), view.audience(), view.description(), view.grantedAt(), view.grantedBy());
    }
}
