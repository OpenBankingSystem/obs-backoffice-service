package ua.obs.backoffice.web.response;

import java.util.List;

public record PaymentPageResponse(List<PaymentResponse> payments, int page, int size, boolean hasNext) {
}
