package ua.obs.backoffice.web.request;

/** The acting employee is always the verified caller; it cannot be submitted. */
public record IdentityStatusChangeRequest(Long expectedSecurityVersion, String status) {
}
