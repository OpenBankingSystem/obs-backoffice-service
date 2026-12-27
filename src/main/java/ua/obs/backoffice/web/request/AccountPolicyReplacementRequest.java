package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import ua.obs.backoffice.web.model.AccountPolicyDefinition;

public record AccountPolicyReplacementRequest(@Min(0) long expectedRevision, @NotNull AccountPolicyDefinition definition) {
}
