package ua.obs.backoffice.web.response;

import java.time.Instant;
import java.util.UUID;
import ua.obs.backoffice.domain.entity.AuditLogEntry;

public record AuditRecordResponse(UUID eventId, String actor, UUID subjectEmployeeId, String action, String result,
        String detail, Instant occurredAt) {
    public static AuditRecordResponse from(AuditLogEntry entry) {
        return new AuditRecordResponse(entry.eventId(), entry.actor(), entry.subjectEmployeeId(), entry.action(),
                entry.result(), entry.detail(), entry.occurredAt());
    }
}
