package ua.obs.backoffice.web.response;

import java.time.Instant;
import java.util.List;

public record MeResponse(EmployeeResponse employee, Instant mfaVerifiedAt, List<EmployeePermissionResponse> permissions) {
}
