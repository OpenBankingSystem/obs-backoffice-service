package ua.obs.backoffice.application.service;

import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;

@Service
public class BusinessAudit {
    private final AuditTrail audit;
    public BusinessAudit(AuditTrail audit) { this.audit = audit; }

    /** No local transaction spans an external side effect. ATTEMPT commits before contacting the owner. */
    public <T> T execute(String action, String resource, Supplier<T> operation) {
        var actor = BusinessRequestContext.employeeId().toString();
        if (action == null || !action.matches("[A-Z_]{1,64}") || resource == null || resource.length() > 700)
            throw new IllegalArgumentException("Invalid business audit descriptor");
        String detail = "request=" + UUID.randomUUID() + " resource=" + resource;
        audit.record(actor, null, action, "ATTEMPT", detail);
        T result;
        try { result = operation.get(); }
        catch (BackofficeProblem failure) {
            audit.record(actor, null, action, failure.httpStatus() >= 500 ? "UNKNOWN" : "REJECTED", detail + " code=" + failure.code());
            throw failure;
        } catch (RuntimeException failure) {
            audit.record(actor, null, action, "UNKNOWN", detail);
            throw failure;
        }
        audit.record(actor, null, action, "SUCCESS", detail);
        return result;
    }

    public void run(String action, String resource, Runnable operation) {
        execute(action, resource, () -> { operation.run(); return null; });
    }
}
