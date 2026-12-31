package ua.obs.backoffice.application.change;

import java.time.Instant;
import java.util.UUID;

record ChangeRequest(UUID id, ChangeKind kind, String companyId, String target, String payload, String payloadDigest, String state,
        UUID requestedBy, String requestedByName, Instant requestedAt, Instant expiresAt, UUID decidedBy, String decidedByName,
        Instant decidedAt, Instant attemptedAt, String outcomeCode, String resultReference) {
    @Override public String toString() { return "ChangeRequest[id=" + id + ", kind=" + kind + ", state=" + state + "]"; }
}
