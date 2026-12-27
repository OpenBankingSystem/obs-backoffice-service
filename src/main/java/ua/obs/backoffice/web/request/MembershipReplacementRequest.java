package ua.obs.backoffice.web.request;

import ua.obs.backoffice.web.model.MembershipPolicy;

/** The company and profile come from the request path; the membership's user is immutable. */
public record MembershipReplacementRequest(Long expectedRevision, String status, MembershipPolicy policy) {
}
