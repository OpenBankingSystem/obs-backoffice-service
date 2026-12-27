package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentReviewPageResponse(List<PaymentReviewResponse> reviews, String nextPageToken) { }
