package ua.obs.backoffice.application.policy;

import java.util.Arrays;
import java.util.Set;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.domain.model.EmployeeIdentity;

@Component
public class PermissionManagementPolicy {
    private static final Set<String> ADMINISTRATIVE_SEGMENTS = Set.of(
            "admin", "administrator", "super_admin", "security", "auth", "identity", "permissions", "roles");

    /** Reserved administrative namespaces cannot be changed or delegated by ordinary administrators. */
    public boolean administrative(String code) {
        return code != null && (code.startsWith("backoffice.")
                || Arrays.stream(code.split("\\.")).anyMatch(ADMINISTRATIVE_SEGMENTS::contains));
    }

    public void requireCatalogMutation(EmployeeIdentity actor, String code) {
        if (!actor.active() || !actor.roles().contains("SUPER_ADMIN")) {
            throw new BackofficeProblem(403, "PERMISSION_MANAGEMENT_DENIED");
        }
    }

    public void requireAssignmentMutation(EmployeeIdentity actor, EmployeeIdentity target, String code) {
        if (!actor.active()) throw new BackofficeProblem(403, "ACCESS_DENIED");
        if (actor.roles().contains("SUPER_ADMIN")) return;
        if (!actor.roles().contains("ADMIN") || administrative(code)) {
            throw new BackofficeProblem(403, "PERMISSION_MANAGEMENT_DENIED");
        }
        if (!target.roles().equals(Set.of("MANAGER"))) {
            throw new BackofficeProblem(403, "PRIVILEGED_EMPLOYEE_PROTECTED");
        }
    }
}
