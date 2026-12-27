package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import ua.obs.backoffice.web.model.CompanyDetails;

/** Full replacement of mutable company details; kind, identifier and bank reference must be absent. */
public record CompanyDetailsReplacementRequest(@Min(1) long expectedRevision, @NotNull CompanyDetails details) {
}
