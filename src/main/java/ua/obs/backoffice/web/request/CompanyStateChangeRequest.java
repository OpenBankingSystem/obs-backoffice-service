package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record CompanyStateChangeRequest(@Min(1) long expectedRevision, @NotBlank String state) {
}
