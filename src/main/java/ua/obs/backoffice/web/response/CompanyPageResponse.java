package ua.obs.backoffice.web.response;

import java.util.List;

public record CompanyPageResponse(List<CompanyResponse> clients, String nextPageToken) {
}
