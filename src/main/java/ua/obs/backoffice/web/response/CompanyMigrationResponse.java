package ua.obs.backoffice.web.response;

import java.time.Instant;
import java.util.List;

public record CompanyMigrationResponse(String migrationId, String legalEntityId, String state,
        List<OnboardingResponse> employees, String failureReason, String rulesVersion,
        Instant createdAt, Instant updatedAt) {
    @Override public String toString() { return "CompanyMigrationResponse[migrationId=" + migrationId + ", state=" + state + "]"; }
}
