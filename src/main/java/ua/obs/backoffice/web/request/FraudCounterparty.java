package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A watchlist identifier. Sent only in request bodies, never in URLs, and never echoed back. */
public record FraudCounterparty(@NotNull Kind kind, @NotBlank @Size(max = 64) String value) {
    public enum Kind { COUNTERPARTY_KIND_ACCOUNT, COUNTERPARTY_KIND_TAX_ID, COUNTERPARTY_KIND_PHONE, COUNTERPARTY_KIND_CARD }

    @Override public String toString() {
        return "FraudCounterparty[" + kind + " REDACTED]";
    }
}
