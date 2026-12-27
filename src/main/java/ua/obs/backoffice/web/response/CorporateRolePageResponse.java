package ua.obs.backoffice.web.response;

import java.util.List;

public record CorporateRolePageResponse(List<CorporateRoleResponse> roles, String nextPageToken) {
}
