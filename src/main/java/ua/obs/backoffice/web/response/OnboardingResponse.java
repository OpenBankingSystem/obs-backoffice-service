package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** Never carries the activation secret: whoever holds it can sign in as the customer. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OnboardingResponse(String onboardingId, String userId, String profileId, String legalEntityId,
        String state, String lastCompletedStep, Instant activationExpiresAt,
        String failureReason, Instant createdAt, Instant updatedAt, String rulesVersion,
        String migrationClassification, String pendingOperation, String sourceSubjectId, String migrationId) {
    @Override public String toString() { return "OnboardingResponse[onboardingId=" + onboardingId + ", state=" + state + "]"; }
}
