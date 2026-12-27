package ua.obs.backoffice.web.request;

/** {@code sourceSubjectId} is an opaque reference from the source system, never a password or tax number. */
public record CustomerIdentityProvisionRequest(String sourceSystem, String sourceSubjectId) {
}
