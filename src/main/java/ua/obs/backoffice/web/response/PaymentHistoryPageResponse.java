package ua.obs.backoffice.web.response;

import java.util.List;

public record PaymentHistoryPageResponse(List<PaymentHistoryResponse> events, int page, int size, boolean hasNext) {
}
