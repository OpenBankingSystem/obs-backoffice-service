package ua.obs.backoffice.web.response;

import java.util.List;

public record ChangeRequestPageResponse(List<ChangeRequestResponse> content, int page, int size, boolean hasNext) {
}
