package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** RELEASE requires label LEGITIMATE; CONFIRMED_FRAUD also watchlists the beneficiary account. Enums use full protobuf names. */
public record FraudReviewResolutionRequest(@NotNull Outcome outcome, @NotNull FraudLabel label, @NotBlank @Size(max = 128) String caseReference) {
    public enum Outcome { REVIEW_OUTCOME_RELEASE, REVIEW_OUTCOME_REJECT }
}
