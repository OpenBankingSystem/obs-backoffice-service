package ua.obs.backoffice.web.response;

import java.util.List;

public record CustomerUserPageResponse(List<CustomerUserSummaryResponse> users, String nextPageToken) {
}
