package ua.obs.backoffice.web.response;

import java.util.List;

public record AccountPageResponse(List<AccountResponse> accounts, String nextPageToken) {
}
