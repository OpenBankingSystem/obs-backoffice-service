package ua.obs.backoffice.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Entity
@Table(name = "audit_log", schema = "backoffice")
public class AuditLogEntry {
    @Id
    @Column(name = "event_id", updatable = false, nullable = false)
    @Generated(event = EventType.INSERT)
    @ColumnDefault("uuidv7()")
    private UUID eventId;

    @Column(nullable = false, updatable = false, length = 512)
    private String actor;

    @Column(name = "subject_employee_id", updatable = false)
    private UUID subjectEmployeeId;

    @Column(nullable = false, updatable = false, length = 64)
    private String action;

    @Column(nullable = false, updatable = false, length = 32)
    private String result;

    @Column(updatable = false, length = 1000)
    private String detail;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected AuditLogEntry() {
    }

    public AuditLogEntry(String actor, UUID subjectEmployeeId, String action, String result, String detail, Instant occurredAt) {
        this.actor = actor;
        this.subjectEmployeeId = subjectEmployeeId;
        this.action = action;
        this.result = result;
        this.detail = detail;
        this.occurredAt = occurredAt;
    }

    public UUID eventId() { return eventId; }
    public String actor() { return actor; }
    public UUID subjectEmployeeId() { return subjectEmployeeId; }
    public String action() { return action; }
    public String result() { return result; }
    public String detail() { return detail; }
    public Instant occurredAt() { return occurredAt; }
}
