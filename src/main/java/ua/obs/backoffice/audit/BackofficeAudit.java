package ua.obs.backoffice.audit;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
@Component
public class BackofficeAudit {
    private final AuditTrail trail;
    public BackofficeAudit(AuditTrail trail) { this.trail = trail; }
    public AuditContext context(UUID employee) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof BackofficePrincipal principal)
            return AuditContext.employee(principal.employeeId(), principal.sessionId()).withIpAddress(principal.clientIp());
        return AuditContext.employee(employee, null);
    }
    public void success(UUID employee, String action, String operation, String resource, String id) {
        trail.success(context(employee), action, operation, resource, id, null);
    }
    public void failure(UUID employee, String action, String operation, String resource, String id, String code, boolean denied) {
        trail.failure(context(employee), action, operation, resource, id, code, denied);
    }
    public static String assignment(UUID employee, String permission) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(permission.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return employee + ":" + java.util.HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
