package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** Activation material is returned only by operations authorized with onboarding.manage. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OnboardingResponse(String onboardingId, String userId, String profileId, String legalEntityId,
        String state, String lastCompletedStep, String activationSecret, Instant activationExpiresAt,
        String failureReason, Instant createdAt, Instant updatedAt, String rulesVersion,
        String migrationClassification, String pendingOperation, String sourceSubjectId, String migrationId) {
    @Override public String toString() { return "OnboardingResponse[onboardingId=" + onboardingId + ", state=" + state + "]"; }
}
