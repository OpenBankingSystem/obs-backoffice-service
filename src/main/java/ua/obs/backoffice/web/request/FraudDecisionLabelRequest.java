package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FraudDecisionLabelRequest(@NotNull FraudLabel label, @NotBlank @Size(max = 128) String caseReference) { }
