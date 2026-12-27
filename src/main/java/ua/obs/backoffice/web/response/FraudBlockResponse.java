package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** Exactly one of userId, network or counterparty is present. A counterparty is shown only as a masked hint. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FraudBlockResponse(String blockId, String userId, String network, CounterpartyHint counterparty, String effect, String status,
                                 String caseReference, String placedByEmployeeId, String placedByPolicy, Instant placedAt, Instant expiresAt,
                                 String liftedByEmployeeId, Instant liftedAt, String liftCaseReference) {
    public record CounterpartyHint(String kind, String hint) { }
}
