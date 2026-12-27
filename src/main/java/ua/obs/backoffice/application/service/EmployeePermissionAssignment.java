package ua.obs.backoffice.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.obs.backoffice.application.policy.PermissionManagementPolicy;
import ua.obs.backoffice.audit.BackofficeAudit;
import ua.obs.backoffice.application.port.AuthDirectoryAccess;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
import ua.obs.backoffice.domain.entity.EmployeePermission;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.domain.repository.PermissionRepository;

@Service
public class EmployeePermissionAssignment {
    private final EmployeePermissionRepository assignments;
    private final PermissionRepository permissions;
    private final AuthDirectoryAccess directory;
    private final EmployeeProfiles profiles;
    private final PermissionManagementPolicy policy;
    private final AuditTrail audit;
    private final BackofficeAudit centralAudit;
    private final Clock clock;

    public EmployeePermissionAssignment(EmployeePermissionRepository assignments, PermissionRepository permissions,
            AuthDirectoryAccess directory, EmployeeProfiles profiles, PermissionManagementPolicy policy,
            AuditTrail audit, Clock clock, BackofficeAudit centralAudit) {
        this.assignments = assignments;
        this.permissions = permissions;
        this.directory = directory;
        this.profiles = profiles;
        this.policy = policy;
        this.audit = audit;
        this.centralAudit = centralAudit;
        this.clock = clock;
    }

    public record ResolvedAccess(List<String> scopes, List<String> audiences) {
    }

    @Transactional(readOnly = true)
    public ResolvedAccess resolveAccess(UUID employeeId) {
        var scopes = new TreeSet<String>();
        var audiences = new TreeSet<String>();
        for (var grant : effectiveForEmployee(employeeId)) {
            scopes.add(grant.code());
            audiences.add(grant.audience());
        }
        return new ResolvedAccess(List.copyOf(scopes), List.copyOf(audiences));
    }

    public record GrantedPermissionView(String code, String audience, String description, Instant grantedAt,
            UUID grantedBy) {
    }

    @Transactional
    public List<GrantedPermissionView> listForEmployee(UUID employeeId) {
        profiles.observe(directory.requireEmployee(employeeId));
        return effectiveForEmployee(employeeId);
    }

    /** Call only after the caller/session or requested employee has been verified against Auth. */
    @Transactional(readOnly = true)
    public List<GrantedPermissionView> effectiveForEmployee(UUID employeeId) {
        return assignments.findByEmployeeIdOrderByPermissionCodeAsc(employeeId).stream().map(grant -> {
            var permission = permissions.findById(grant.permissionCode())
                    .orElseThrow(() -> new BackofficeProblem(503, "PERMISSION_CATALOG_INCONSISTENT"));
            return new GrantedPermissionView(grant.permissionCode(), permission.audience(), permission.description(),
                    grant.grantedAt(), grant.grantedBy());
        }).toList();
    }

    @Transactional
    public void grant(UUID employeeId, String permissionCode, EmployeeIdentity actor) {
        var target = directory.requireEmployee(employeeId);
        policy.requireAssignmentMutation(actor, target, permissionCode);
        if (!target.active()) throw new BackofficeProblem(409, "EMPLOYEE_INACTIVE");
        if (!permissions.existsById(permissionCode)) throw new BackofficeProblem(404, "PERMISSION_NOT_FOUND");
        profiles.observe(target);
        if (assignments.existsByEmployeeIdAndPermissionCode(employeeId, permissionCode)) return;
        assignments.save(new EmployeePermission(employeeId, permissionCode, actor.employeeId(), clock.instant()));
        audit.record(actor.employeeId().toString(), employeeId, "PERMISSION_GRANTED", "SUCCESS", permissionCode);
        centralAudit.success(actor.employeeId(), "PERMISSION_GRANTED", "CREATE", "EMPLOYEE_PERMISSION", BackofficeAudit.assignment(employeeId, permissionCode));
    }

    @Transactional
    public void revoke(UUID employeeId, String permissionCode, EmployeeIdentity actor) {
        var target = directory.requireEmployee(employeeId);
        policy.requireAssignmentMutation(actor, target, permissionCode);
        profiles.observe(target);
        if (!assignments.existsByEmployeeIdAndPermissionCode(employeeId, permissionCode)) return;
        assignments.deleteByEmployeeIdAndPermissionCode(employeeId, permissionCode);
        audit.record(actor.employeeId().toString(), employeeId, "PERMISSION_REVOKED", "SUCCESS", permissionCode);
        centralAudit.success(actor.employeeId(), "PERMISSION_REVOKED", "DELETE", "EMPLOYEE_PERMISSION", BackofficeAudit.assignment(employeeId, permissionCode));
    }
}
