package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AuditEventSearchRequest(@NotNull @Valid AuditFilterRequest filter,
                                      @Min(1) @Max(200) Integer size, @Size(max = 256) String pageToken) { }
