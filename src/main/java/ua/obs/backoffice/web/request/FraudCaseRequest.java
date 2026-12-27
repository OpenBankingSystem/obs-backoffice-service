package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FraudCaseRequest(@NotBlank @Size(max = 128) String caseReference) { }
