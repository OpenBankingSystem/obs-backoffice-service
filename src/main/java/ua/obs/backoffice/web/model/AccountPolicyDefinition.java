package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Payment caps of a company; mirrors {@code obs.account.v1.PolicyDefinition}. Who may see or use an account is set as
 * ALLOW/DENY exceptions on the person's membership in the access service, not here.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountPolicyDefinition(List<PaymentLimit> limits) {

    /** Minor units are 64-bit and travel as decimal strings to stay exact in JavaScript. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentLimit(String userId, String accountId, String currencyCode,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long maxAmountMinor, Boolean enabled) {
    }
}
