package ua.obs.backoffice.web.response;

import java.util.List;

public record MembershipPageResponse(List<MembershipResponse> memberships, String nextPageToken) {
}
