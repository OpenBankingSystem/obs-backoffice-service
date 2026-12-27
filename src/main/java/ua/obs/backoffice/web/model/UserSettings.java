package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Customer presentation preferences; mirrors {@code obs.userprofile.v1.UserSettings}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UserSettings(String language, String theme, String timeZone, String tableSettingsJson,
        String lastCompanyId, String preferredCurrency) {
}
