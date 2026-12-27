package ua.obs.backoffice.audit;
import java.util.UUID;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
@Aspect @Component @Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class BackofficeAuditFailureAspect {
    private final BackofficeAudit audit;
    public BackofficeAuditFailureAspect(BackofficeAudit audit) { this.audit = audit; }
    @Around("execution(public * ua.obs.backoffice.application.service.PermissionCatalog.create(..)) || execution(public * ua.obs.backoffice.application.service.PermissionCatalog.update(..)) || execution(public * ua.obs.backoffice.application.service.PermissionCatalog.delete(..)) || execution(public * ua.obs.backoffice.application.service.EmployeePermissionAssignment.grant(..)) || execution(public * ua.obs.backoffice.application.service.EmployeePermissionAssignment.revoke(..))")
    public Object record(ProceedingJoinPoint call) throws Throwable {
        String method = ((MethodSignature) call.getSignature()).getMethod().getName(); Object[] args = call.getArgs();
        var actor = (EmployeeIdentity) args[args.length - 1];
        String operation = switch (method) { case "create", "grant" -> "CREATE"; case "delete", "revoke" -> "DELETE"; default -> "UPDATE"; };
        String action = switch (method) { case "create" -> "PERMISSION_CREATED"; case "update" -> "PERMISSION_UPDATED"; case "delete" -> "PERMISSION_DELETED"; case "grant" -> "PERMISSION_GRANTED"; default -> "PERMISSION_REVOKED"; };
        boolean assignment = args[0] instanceof UUID;
        String resource = assignment ? "EMPLOYEE_PERMISSION" : "PERMISSION";
        String id = assignment ? BackofficeAudit.assignment((UUID) args[0], (String) args[1])
                : args[0] instanceof String code && code.matches("[a-z][a-z0-9_.]{0,99}") ? code : null;
        var probe = AuditFailureState.openProbe();
        try { return call.proceed(); }
        catch (Throwable failure) {
            if (probe.committed()) throw failure;
            if (failure instanceof org.springframework.transaction.TransactionSystemException || failure instanceof org.springframework.transaction.HeuristicCompletionException) { AuditFailureState.markRecorded(); throw failure; }
            String code = failure instanceof BackofficeProblem problem ? problem.code() : "PERMISSION_OPERATION_FAILED";
            audit.failure(actor.employeeId(), action, operation, resource, id, code, failure instanceof BackofficeProblem problem && problem.httpStatus() < 500);
            throw failure;
        } finally { probe.close(); }
    }
}
