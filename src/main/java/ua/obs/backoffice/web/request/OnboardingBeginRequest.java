package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import ua.obs.backoffice.web.model.MembershipPolicy;
import ua.obs.backoffice.web.model.PersonalData;
import ua.obs.backoffice.web.model.UserSettings;

/** The company comes from the path; a supplied legalEntityId must agree. Kafka policy comes from pinned Rules. */
public record OnboardingBeginRequest(@Size(max = 36) String legalEntityId,
        @NotBlank @Size(max = 255) String loginIdentifier,
        @NotBlank @Size(max = 100) String sourceSystem,
        @NotBlank @Size(max = 255) String sourceSubjectId,
        @NotNull @Valid PersonalData personal, @Valid UserSettings settings,
        @Valid MembershipPolicy membershipPolicy, @Size(max = 100) String rulesVersion,
        @Size(max = 100) List<@NotBlank @Size(max = 255) String> legacyRoles,
        @Size(max = 100) List<@NotBlank @Size(max = 255) String> legacyPermissions) {
    @Override public String toString() { return "OnboardingBeginRequest[REDACTED]"; }
}
