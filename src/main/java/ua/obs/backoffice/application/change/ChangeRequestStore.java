package ua.obs.backoffice.application.change;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChangeRequestStore {
    private static final String SELECT = """
            SELECT c.*, requester.display_name AS requested_by_name, decider.display_name AS decided_by_name
              FROM backoffice.change_requests c
              LEFT JOIN backoffice.employee_profiles requester ON requester.employee_id = c.requested_by
              LEFT JOIN backoffice.employee_profiles decider ON decider.employee_id = c.decided_by
            """;
    private final JdbcClient jdbc;

    ChangeRequestStore(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** False when this key was already used. */
    boolean insert(ChangeRequest request, String idempotencyKey) {
        return jdbc.sql("""
                INSERT INTO backoffice.change_requests
                    (id, kind, company_id, target, payload, payload_digest, idempotency_key, state, requested_by, requested_at, expires_at)
                VALUES (:id, :kind, CAST(:company AS uuid), :target, :payload, :digest, :key, 'PENDING', :requester, :requested, :expires)
                ON CONFLICT (idempotency_key) DO NOTHING
                """).param("id", request.id()).param("kind", request.kind().name()).param("company", request.companyId())
                .param("target", request.target()).param("payload", request.payload()).param("digest", request.payloadDigest())
                .param("key", idempotencyKey).param("requester", request.requestedBy())
                .param("requested", Timestamp.from(request.requestedAt())).param("expires", Timestamp.from(request.expiresAt())).update() == 1;
    }

    ChangeRequest byKey(String idempotencyKey) {
        return jdbc.sql(SELECT + " WHERE c.idempotency_key = :key").param("key", idempotencyKey).query(ChangeRequestStore::map).single();
    }

    Optional<ChangeRequest> find(UUID id) {
        return jdbc.sql(SELECT + " WHERE c.id = :id").param("id", id).query(ChangeRequestStore::map).optional();
    }

    Optional<ChangeRequest> lock(UUID id) {
        return jdbc.sql(SELECT + " WHERE c.id = :id FOR UPDATE OF c").param("id", id).query(ChangeRequestStore::map).optional();
    }

    List<ChangeRequest> list(Collection<String> kinds, boolean openOnly, int limit, long offset) {
        return jdbc.sql(SELECT + " WHERE c.kind IN (:kinds)" + (openOnly ? " AND c.state IN ('PENDING', 'EXECUTING')" : "")
                + " ORDER BY c.requested_at DESC, c.id LIMIT :limit OFFSET :offset")
                .param("kinds", kinds).param("limit", limit).param("offset", offset).query(ChangeRequestStore::map).list();
    }

    void executing(UUID id, UUID employee, Instant now) {
        jdbc.sql("""
                UPDATE backoffice.change_requests SET state = 'EXECUTING', decided_by = :employee,
                       decided_at = COALESCE(decided_at, :now), attempted_at = :now, outcome_code = NULL WHERE id = :id
                """).param("id", id).param("employee", employee).param("now", Timestamp.from(now)).update();
    }

    /** The owner may or may not have applied the change: keep the request so the same approval can be repeated. */
    void unconfirmed(UUID id, String code) {
        jdbc.sql("UPDATE backoffice.change_requests SET attempted_at = NULL, outcome_code = :code WHERE id = :id AND state = 'EXECUTING'")
                .param("id", id).param("code", code).update();
    }

    void close(UUID id, String state, String code, String reference) {
        jdbc.sql("""
                UPDATE backoffice.change_requests SET state = :state, payload = NULL, outcome_code = :code, result_reference = :reference
                 WHERE id = :id AND state = 'EXECUTING'
                """).param("id", id).param("state", state).param("code", code).param("reference", reference).update();
    }

    void reject(UUID id, UUID employee, Instant now) {
        jdbc.sql("""
                UPDATE backoffice.change_requests SET state = 'REJECTED', payload = NULL, decided_by = :employee, decided_at = :now
                 WHERE id = :id AND state = 'PENDING'
                """).param("id", id).param("employee", employee).param("now", Timestamp.from(now)).update();
    }

    int expire(Instant now) {
        return jdbc.sql("""
                UPDATE backoffice.change_requests
                   SET state = CASE state WHEN 'PENDING' THEN 'EXPIRED' ELSE 'FAILED' END, payload = NULL,
                       outcome_code = CASE state WHEN 'PENDING' THEN NULL ELSE 'OUTCOME_UNKNOWN' END
                 WHERE state IN ('PENDING', 'EXECUTING') AND expires_at <= :now
                """).param("now", Timestamp.from(now)).update();
    }

    private static ChangeRequest map(ResultSet row, int number) throws SQLException {
        return new ChangeRequest(row.getObject("id", UUID.class), ChangeKind.valueOf(row.getString("kind")), row.getString("company_id"),
                row.getString("target"), row.getString("payload"), row.getString("payload_digest"), row.getString("state"),
                row.getObject("requested_by", UUID.class), row.getString("requested_by_name"), instant(row, "requested_at"),
                instant(row, "expires_at"), row.getObject("decided_by", UUID.class), row.getString("decided_by_name"),
                instant(row, "decided_at"), instant(row, "attempted_at"), row.getString("outcome_code"), row.getString("result_reference"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
