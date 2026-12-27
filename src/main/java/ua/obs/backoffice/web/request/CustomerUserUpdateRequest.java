package ua.obs.backoffice.web.request;

import ua.obs.backoffice.web.model.PersonalData;

/** {@code updateMask} lists camelCase PersonalData fields, for example {@code "email,phoneNum"}. */
public record CustomerUserUpdateRequest(Long expectedVersion, PersonalData personal, String updateMask) {
}
