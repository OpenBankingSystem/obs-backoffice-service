package ua.obs.backoffice.infrastructure.security;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;

@Component("businessAuthorization")
public class BusinessAuthorization {
    private static final Set<String> READS = Set.of("corporate.clients.read", "customers.users.read",
            "corporate.memberships.read", "account.limits.read", "payments.read", "fraud.read",
            "corporate.roles.read", "cards.read", "payroll.read", "onboarding.read", "compliance.read", "templates.read", "acquiring.read", "tickets.read");
    private static final Set<String> WRITES = Set.of("corporate.clients.manage", "customers.users.manage",
            "corporate.memberships.manage", "account.limits.manage", "corporate.roles.manage",
            "cards.manage", "payroll.manage", "onboarding.manage", "templates.manage", "acquiring.manage", "tickets.manage", "tickets.reassign");
    private static final Set<String> MANAGER_WRITES = Set.of("corporate.clients.manage", "account.limits.manage", "tickets.manage");
    private static final Set<String> PRIVILEGED_READERS = Set.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR");
    /** Blocking customers, resolving payment holds, deciding on sanctions matches and labelling fraud are security-team decisions, not administration. */
    private static final Set<String> SECURITY_WRITES = Set.of("fraud.manage", "compliance.manage");
    private static final Set<String> ACTIVITY_READERS = Set.of("SUPER_ADMIN", "SECURITY", "REGULATOR");
    private static final Map<String, String> REVIEW_QUEUES = new TreeMap<>(Map.of("FRAUD", "fraud.read", "SANCTIONS", "compliance.read",
            "TICKETS", "tickets.read", "MERCHANTS", "acquiring.read"));
    private static final String ACTIVITY_READ = "reports.activity.read";
    private final Set<ActivityScope> activityScopes;
    private final EmployeePermissionRepository grants;
    private final AuditTrail audit;

    public BusinessAuthorization(EmployeePermissionRepository grants, AuditTrail audit,
                                 @Value("${backoffice.activity-scopes:}") String scopes) {
        this.activityScopes = ActivityScope.parse(scopes);
        this.grants = grants;
        this.audit = audit;
    }

    // A user-only scope permits that user's cross-company history. A combined filter always requires a company scope.
    public boolean canReadActivity(Authentication authentication, UUID clientId, UUID userId) {
        if (authentication == null || !authentication.isAuthenticated() || (clientId == null && userId == null)
                || !(authentication.getPrincipal() instanceof BackofficePrincipal actor)) return false;
        ActivityScope requested = clientId != null ? new ActivityScope(actor.employeeId(), "company", clientId)
                : new ActivityScope(actor.employeeId(), "user", userId);
        boolean allowed = actor.roles().stream().anyMatch(ACTIVITY_READERS::contains)
                || (actor.roles().contains("MANAGER") && !actor.roles().contains("ADMIN")
                && activityScopes.contains(requested)
                && grants.existsByEmployeeIdAndPermissionCode(actor.employeeId(), ACTIVITY_READ));
        if (!allowed) audit.record(actor.employeeId().toString(), null, "BUSINESS_ACCESS", "DENIED", ACTIVITY_READ);
        return allowed;
    }

    private record ActivityScope(UUID employee, String kind, UUID subject) {
        static Set<ActivityScope> parse(String configured) {
            if (configured.isBlank()) return Set.of();
            Set<ActivityScope> scopes = new HashSet<>();
            for (String entry : configured.split(",", -1)) {
                String[] parts = entry.strip().split(":", -1);
                if (parts.length != 3 || !Set.of("company", "user").contains(parts[1]))
                    throw new IllegalArgumentException("Invalid BACKOFFICE_ACTIVITY_SCOPES entry");
                scopes.add(new ActivityScope(uuid(parts[0]), parts[1], uuid(parts[2])));
            }
            return Set.copyOf(scopes);
        }

        private static UUID uuid(String text) {
            UUID id = UUID.fromString(text);
            if (!id.toString().equalsIgnoreCase(text) || id.variant() != 2)
                throw new IllegalArgumentException("Invalid BACKOFFICE_ACTIVITY_SCOPES UUID");
            return id;
        }
    }

    /** Queues of the bank work report open with the read permission of their own section. */
    public List<String> reviewQueues(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof BackofficePrincipal actor)) return List.of();
        return REVIEW_QUEUES.entrySet().stream().filter(queue -> allowed(actor, queue.getValue())).map(Map.Entry::getKey).toList();
    }

    public boolean canReadReviews(Authentication authentication) {
        boolean allowed = !reviewQueues(authentication).isEmpty();
        if (!allowed && authentication != null && authentication.getPrincipal() instanceof BackofficePrincipal actor)
            audit.record(actor.employeeId().toString(), null, "BUSINESS_ACCESS", "DENIED", "reports.reviews");
        return allowed;
    }

    public boolean can(Authentication authentication, String capability) {
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof BackofficePrincipal actor)) return false;
        boolean allowed = allowed(actor, capability);
        if (!allowed) audit.record(actor.employeeId().toString(), null, "BUSINESS_ACCESS", "DENIED", capability);
        return allowed;
    }

    /** The same rule without an audit record, for choosing what to show. */
    public boolean permits(BackofficePrincipal actor, String capability) { return allowed(actor, capability); }

    private boolean allowed(BackofficePrincipal actor, String capability) {
        boolean read = READS.contains(capability);
        boolean write = WRITES.contains(capability);
        return (read && actor.roles().stream().anyMatch(PRIVILEGED_READERS::contains))
                || (write && (actor.roles().contains("ADMIN") || actor.roles().contains("SUPER_ADMIN")))
                || (SECURITY_WRITES.contains(capability) && actor.roles().contains("SECURITY"))
                || ((read || MANAGER_WRITES.contains(capability)) && actor.roles().contains("MANAGER")
                && grants.existsByEmployeeIdAndPermissionCode(actor.employeeId(), capability));
    }
}
