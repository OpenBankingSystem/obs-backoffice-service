package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** The payload is the submitted change, shown to the requester and to employees who may approve it. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChangeRequestResponse(UUID changeRequestId, String kind, String companyId, String target, String state,
        UUID requestedBy, String requestedByName, Instant requestedAt, Instant expiresAt, UUID decidedBy, String decidedByName,
        Instant decidedAt, String outcomeCode, String resultReference, JsonNode payload) {
    @Override public String toString() { return "ChangeRequestResponse[id=" + changeRequestId + ", state=" + state + "]"; }
}
