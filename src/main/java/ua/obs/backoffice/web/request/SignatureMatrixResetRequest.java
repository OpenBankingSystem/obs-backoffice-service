package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The reason is for the second employee: why the company cannot approve the change itself. */
public record SignatureMatrixResetRequest(@Min(1) long expectedRevision, @NotBlank @Size(max = 500) String reason) {
}
