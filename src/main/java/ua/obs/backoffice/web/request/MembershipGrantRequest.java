package ua.obs.backoffice.web.request;

import ua.obs.backoffice.web.model.MembershipPolicy;

/** The company comes from the request path. */
public record MembershipGrantRequest(String userId, MembershipPolicy policy) {
}
