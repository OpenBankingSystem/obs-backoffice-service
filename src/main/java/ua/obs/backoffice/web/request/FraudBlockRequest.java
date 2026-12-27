package ua.obs.backoffice.web.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Exactly one subject: a customer, a network (canonical CIDR) or a watchlisted counterparty identifier. */
public record FraudBlockRequest(@NotNull @Valid Subject subject, @NotNull Effect effect, @NotNull Instant expiresAt,
                                @NotBlank @Size(max = 128) String caseReference) {
    public record Subject(UUID userId, @Size(max = 64) String network, @Valid FraudCounterparty counterparty) { }

    public enum Effect { BLOCK_EFFECT_STEP_UP, BLOCK_EFFECT_DENY }
}
