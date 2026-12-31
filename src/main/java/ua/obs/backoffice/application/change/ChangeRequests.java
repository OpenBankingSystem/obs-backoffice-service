package ua.obs.backoffice.application.change;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.audit.BackofficeAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.infrastructure.security.BusinessAuthorization;
import ua.obs.backoffice.web.response.ChangeRequestPageResponse;
import ua.obs.backoffice.web.response.ChangeRequestResponse;

/** Two-person rule: one employee asks for the change, another one approves it, and only then does its owner see it. */
@Service
public class ChangeRequests {
    static final Duration LIFETIME = Duration.ofDays(7);
    /** Longer than any call to an owner, so two attempts of one approval never overlap. */
    private static final Duration ATTEMPT = Duration.ofSeconds(30);
    private final ChangeRequestStore store;
    private final ChangeExecution execution;
    private final BusinessAuthorization authorization;
    private final AuditTrail audit;
    private final BackofficeAudit centralAudit;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final Clock clock;

    public ChangeRequests(ChangeRequestStore store, ChangeExecution execution, BusinessAuthorization authorization, AuditTrail audit,
            BackofficeAudit centralAudit, PlatformTransactionManager transactions, JsonMapper json, Clock clock) {
        this.store = store;
        this.execution = execution;
        this.authorization = authorization;
        this.audit = audit;
        this.centralAudit = centralAudit;
        this.transaction = new TransactionTemplate(transactions);
        this.json = json;
        this.clock = clock;
    }

    /** The controller has already checked that the employee may ask for this kind of change. */
    public ChangeRequestResponse submit(ChangeKind kind, String companyId, String target, Object payload, String key) {
        UUID employee = BusinessRequestContext.employeeId();
        String scopedKey = BusinessRequestContext.idempotencyKey(key);
        execution.validate(kind, companyId, target, payload);
        String body = json.writeValueAsString(payload);
        String digest = digest(kind + "\n" + companyId + "\n" + target + "\n" + body);
        Instant now = clock.instant();
        var request = new ChangeRequest(UUID.randomUUID(), kind, companyId, target, body, digest, "PENDING", employee, null, now,
                now.plus(LIFETIME), null, null, null, null, null, null);
        return transaction.execute(tx -> {
            if (store.insert(request, scopedKey)) record(request, employee, "CHANGE_REQUESTED", "CREATE");
            var saved = store.byKey(scopedKey);
            if (!saved.payloadDigest().equals(digest)) throw new BackofficeProblem(409, "IDEMPOTENCY_CONFLICT");
            return response(saved, true);
        });
    }

    public ChangeRequestPageResponse list(boolean openOnly, int page, int size) {
        var kinds = Arrays.stream(ChangeKind.values()).filter(kind -> authorization.permits(actor(), kind.readCapability())
                || authorization.permits(actor(), kind.manageCapability())).map(Enum::name).toList();
        if (kinds.isEmpty()) throw new AccessDeniedException("No change request may be read");
        var rows = store.list(kinds, openOnly, size + 1, (long) page * size);
        // Personal data in a request is opened one request at a time.
        List<ChangeRequestResponse> content = rows.stream().limit(size).map(row -> response(row, false)).toList();
        return new ChangeRequestPageResponse(content, page, size, rows.size() > size);
    }

    public ChangeRequestResponse get(UUID id) {
        var request = store.find(id).orElseThrow(ChangeRequests::notFound);
        boolean reviewer = authorization.permits(actor(), request.kind().manageCapability());
        if (!reviewer && !authorization.permits(actor(), request.kind().readCapability())) throw notFound();
        return response(request, reviewer);
    }

    public ChangeRequestResponse approve(UUID id) {
        UUID employee = BusinessRequestContext.employeeId();
        var request = transaction.execute(tx -> {
            var row = store.lock(id).orElseThrow(ChangeRequests::notFound);
            requireReviewer(row);
            if (row.requestedBy().equals(employee)) throw new BackofficeProblem(403, "SECOND_EMPLOYEE_REQUIRED");
            Instant now = clock.instant();
            if (row.state().equals("EXECUTED") && employee.equals(row.decidedBy())) return row;
            // Owners deduplicate by employee, so only the same approver can safely repeat an unconfirmed attempt.
            boolean repeat = row.state().equals("EXECUTING") && employee.equals(row.decidedBy());
            if (!repeat && !row.state().equals("PENDING")) throw new BackofficeProblem(409, "CHANGE_ALREADY_DECIDED");
            if (!row.expiresAt().isAfter(now)) throw new BackofficeProblem(409, "CHANGE_EXPIRED");
            if (repeat && row.attemptedAt() != null && row.attemptedAt().plus(ATTEMPT).isAfter(now))
                throw new BackofficeProblem(409, "CHANGE_IN_PROGRESS");
            store.executing(id, employee, now);
            if (!repeat) record(row, employee, "CHANGE_APPROVED", "UPDATE");
            return row;
        });
        if (!request.state().equals("EXECUTED")) execute(request, employee);
        return response(store.find(id).orElseThrow(ChangeRequests::notFound), false);
    }

    /** The requester may withdraw the request; anyone else needs the right to approve it. */
    public ChangeRequestResponse reject(UUID id) {
        UUID employee = BusinessRequestContext.employeeId();
        transaction.executeWithoutResult(tx -> {
            var row = store.lock(id).orElseThrow(ChangeRequests::notFound);
            if (!row.requestedBy().equals(employee)) requireReviewer(row);
            if (row.state().equals("REJECTED") && employee.equals(row.decidedBy())) return;
            if (!row.state().equals("PENDING")) throw new BackofficeProblem(409, "CHANGE_ALREADY_DECIDED");
            store.reject(id, employee, clock.instant());
            record(row, employee, "CHANGE_REJECTED", "UPDATE");
        });
        return response(store.find(id).orElseThrow(ChangeRequests::notFound), false);
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    void expire() { store.expire(clock.instant()); }

    /** No local transaction spans the call. A definite refusal closes the request; anything else can be repeated. */
    private void execute(ChangeRequest request, UUID employee) {
        String reference;
        try {
            var payload = json.readValue(request.payload(), request.kind().payload());
            reference = execution.execute(request.kind(), request.companyId(), request.target(), payload, "change:" + request.id());
        } catch (BackofficeProblem failure) {
            boolean refused = failure.httpStatus() < 500 && failure.httpStatus() != 429;
            transaction.executeWithoutResult(tx -> {
                if (refused) store.close(request.id(), "FAILED", failure.code(), null);
                else store.unconfirmed(request.id(), failure.code());
            });
            throw failure;
        } catch (RuntimeException failure) {
            store.unconfirmed(request.id(), "INTERNAL_ERROR");
            throw failure;
        }
        String result = reference;
        transaction.executeWithoutResult(tx -> {
            store.close(request.id(), "EXECUTED", null, result);
            record(request, employee, "CHANGE_EXECUTED", "UPDATE");
        });
    }

    private void requireReviewer(ChangeRequest request) {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (!authorization.can(authentication, request.kind().manageCapability()))
            throw new AccessDeniedException("The change may not be decided by this employee");
    }

    private void record(ChangeRequest request, UUID employee, String action, String operation) {
        audit.record(employee.toString(), null, action, "SUCCESS", "change=" + request.id() + " kind=" + request.kind()
                + " company=" + request.companyId() + " target=" + request.target() + " requestedBy=" + request.requestedBy());
        centralAudit.success(employee, action, operation, "CHANGE_REQUEST", request.id().toString());
    }

    private ChangeRequestResponse response(ChangeRequest row, boolean withPayload) {
        boolean expired = row.state().equals("PENDING") && !row.expiresAt().isAfter(clock.instant());
        return new ChangeRequestResponse(row.id(), row.kind().name(), row.companyId(), row.target(), expired ? "EXPIRED" : row.state(),
                row.requestedBy(), row.requestedByName(), row.requestedAt(), row.expiresAt(), row.decidedBy(), row.decidedByName(),
                row.decidedAt(), row.outcomeCode(), row.resultReference(),
                withPayload && !expired && row.payload() != null ? json.readTree(row.payload()) : null);
    }

    private static BackofficePrincipal actor() { return BusinessRequestContext.principal(); }
    private static BackofficeProblem notFound() { return new BackofficeProblem(404, "RESOURCE_NOT_FOUND"); }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
