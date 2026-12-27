package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import ua.obs.backoffice.web.model.CompanyDetails;
import ua.obs.backoffice.web.model.PersonalData;
import ua.obs.backoffice.web.model.UserSettings;

/** Exactly one existing company ID or approved company snapshot is required; no caller-supplied effective policy. */
public record CompanyMigrationBeginRequest(@NotBlank @Size(max = 100) String sourceSystem,
        @Size(max = 36) String legalEntityId, @Valid CompanyDetails companyDetails,
        @NotBlank @Size(max = 100) String rulesVersion,
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Employee> employees) {
    @Override public String toString() { return "CompanyMigrationBeginRequest[REDACTED]"; }

    public record Employee(@NotBlank @Size(max = 255) String sourceSubjectId,
            @NotBlank @Size(max = 255) String loginIdentifier,
            @NotNull @Valid PersonalData personal, @Valid UserSettings settings,
            @Size(max = 100) List<@NotBlank @Size(max = 255) String> legacyRoles,
            @Size(max = 100) List<@NotBlank @Size(max = 255) String> legacyPermissions) {
        @Override public String toString() { return "MigrationEmployee[REDACTED]"; }
    }
}
