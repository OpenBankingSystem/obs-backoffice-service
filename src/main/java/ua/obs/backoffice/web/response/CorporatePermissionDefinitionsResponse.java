package ua.obs.backoffice.web.response;

import java.util.List;
import ua.obs.backoffice.web.model.CorporateRolePermission;

public record CorporatePermissionDefinitionsResponse(List<CorporateRolePermission> permissions) {
}
