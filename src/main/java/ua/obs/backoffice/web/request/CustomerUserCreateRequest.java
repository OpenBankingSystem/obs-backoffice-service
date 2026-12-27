package ua.obs.backoffice.web.request;

import ua.obs.backoffice.web.model.PersonalData;
import ua.obs.backoffice.web.model.UserSettings;

/** {@code userId} is the UUID v7 returned by identity provisioning; absent settings use configured defaults. */
public record CustomerUserCreateRequest(String userId, PersonalData personal, UserSettings settings) {
}
