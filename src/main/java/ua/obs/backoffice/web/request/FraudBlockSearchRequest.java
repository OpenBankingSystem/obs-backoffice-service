package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FraudBlockSearchRequest(@NotNull @Valid FraudCounterparty counterparty, Boolean includeInactive,
                                      @Min(1) @Max(100) Integer pageSize, @Size(max = 64) String pageToken) { }
