package ua.obs.backoffice.application.service;

import java.time.Clock;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.obs.backoffice.application.policy.PermissionManagementPolicy;
import ua.obs.backoffice.audit.BackofficeAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
import ua.obs.backoffice.domain.entity.Permission;
import ua.obs.backoffice.domain.repository.PermissionRepository;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;

@Service
public class PermissionCatalog {
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");

    private final PermissionRepository permissions;
    private final EmployeePermissionRepository assignments;
    private final PermissionManagementPolicy policy;
    private final AuditTrail audit;
    private final BackofficeAudit centralAudit;
    private final Clock clock;

    public PermissionCatalog(PermissionRepository permissions, EmployeePermissionRepository assignments,
            PermissionManagementPolicy policy, AuditTrail audit, Clock clock, BackofficeAudit centralAudit) {
        this.permissions = permissions;
        this.assignments = assignments;
        this.policy = policy;
        this.audit = audit;
        this.centralAudit = centralAudit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Permission> list() {
        return permissions.findAllByOrderByCodeAsc();
    }

    @Transactional(readOnly = true)
    public Permission get(String code) {
        return permissions.findById(code).orElseThrow(() -> new BackofficeProblem(404, "PERMISSION_NOT_FOUND"));
    }

    @Transactional
    public Permission create(String code, String audience, String description, EmployeeIdentity actor) {
        policy.requireCatalogMutation(actor, code);
        if (code == null || !CODE_PATTERN.matcher(code).matches()) {
            throw new BackofficeProblem(400, "INVALID_PERMISSION_CODE");
        }
        if (audience == null || audience.isBlank() || audience.length() > 100) {
            throw new BackofficeProblem(400, "INVALID_AUDIENCE");
        }
        if (description == null || description.isBlank() || description.length() > 500) {
            throw new BackofficeProblem(400, "INVALID_DESCRIPTION");
        }
        if (permissions.existsById(code)) {
            throw new BackofficeProblem(409, "PERMISSION_ALREADY_EXISTS");
        }
        var permission = permissions.save(new Permission(code, audience, description, clock.instant()));
        audit.record(actor.employeeId().toString(), null, "PERMISSION_CREATED", "SUCCESS", code);
        centralAudit.success(actor.employeeId(), "PERMISSION_CREATED", "CREATE", "PERMISSION", code);
        return permission;
    }

    @Transactional
    public Permission update(String code, String audience, String description, EmployeeIdentity actor) {
        policy.requireCatalogMutation(actor, code);
        if (audience != null && (audience.isBlank() || audience.length() > 100)) {
            throw new BackofficeProblem(400, "INVALID_AUDIENCE");
        }
        if (description != null && (description.isBlank() || description.length() > 500)) {
            throw new BackofficeProblem(400, "INVALID_DESCRIPTION");
        }
        Permission permission = get(code);
        if ((audience == null || audience.equals(permission.audience())) && (description == null || description.equals(permission.description()))) return permission;
        permission.update(audience, description);
        audit.record(actor.employeeId().toString(), null, "PERMISSION_UPDATED", "SUCCESS", code);
        centralAudit.success(actor.employeeId(), "PERMISSION_UPDATED", "UPDATE", "PERMISSION", code);
        return permission;
    }

    @Transactional
    public void delete(String code, EmployeeIdentity actor) {
        policy.requireCatalogMutation(actor, code);
        Permission permission = get(code);
        if (assignments.countByPermissionCode(permission.code()) > 0) {
            throw new BackofficeProblem(409, "PERMISSION_IN_USE");
        }
        permissions.delete(permission);
        audit.record(actor.employeeId().toString(), null, "PERMISSION_DELETED", "SUCCESS", code);
        centralAudit.success(actor.employeeId(), "PERMISSION_DELETED", "DELETE", "PERMISSION", code);
    }
}
