package ua.obs.backoffice.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;

class BusinessAuthorizationTest {
    private final EmployeePermissionRepository grants = mock(EmployeePermissionRepository.class);
    private final AuditTrail audit = mock(AuditTrail.class);
    private final BusinessAuthorization policy = new BusinessAuthorization(grants, audit, "");
    private final UUID employee = UUID.randomUUID();

    @Test void managerNeedsSeparateLiveGrantsAndCannotManageUsersOrMemberships() {
        var manager = actor("MANAGER");
        assertThat(policy.can(manager, "corporate.clients.read")).isFalse();
        assertThat(policy.can(manager, "corporate.clients.manage")).isFalse();
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "corporate.clients.read")).thenReturn(true);
        assertThat(policy.can(manager, "corporate.clients.read")).isTrue();
        assertThat(policy.can(manager, "corporate.clients.manage")).isFalse();
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "corporate.clients.manage")).thenReturn(true);
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "account.limits.manage")).thenReturn(true);
        assertThat(policy.can(manager, "corporate.clients.manage")).isTrue();
        assertThat(policy.can(manager, "account.limits.manage")).isTrue();
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "customers.users.manage")).thenReturn(true);
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "corporate.memberships.manage")).thenReturn(true);
        assertThat(policy.can(manager, "customers.users.manage")).isFalse();
        assertThat(policy.can(manager, "corporate.memberships.manage")).isFalse();
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "corporate.clients.manage")).thenReturn(false);
        assertThat(policy.can(manager, "corporate.clients.manage")).isFalse();
    }

    @Test void regulatorAndSecurityReadBusinessDataButNeverWriteEvenWithGrants() {
        for (var role : Set.of("REGULATOR", "SECURITY")) {
            var reader = actor(role);
            for (var capability : Set.of("corporate.clients.read", "customers.users.read", "corporate.memberships.read", "account.limits.read", "payments.read"))
                assertThat(policy.can(reader, capability)).isTrue();
            for (var capability : Set.of("corporate.clients.manage", "customers.users.manage", "corporate.memberships.manage", "account.limits.manage"))
                assertThat(policy.can(reader, capability)).isFalse();
        }
    }

    @Test void onlyKnownCapabilitiesAreRecognizedAndBothAdministratorsCanManage() {
        for (var role : Set.of("ADMIN", "SUPER_ADMIN")) {
            var administrator = actor(role);
            assertThat(policy.can(administrator, "payments.read")).isTrue();
            for (var capability : Set.of("corporate.clients.manage", "customers.users.manage", "corporate.memberships.manage", "account.limits.manage"))
                assertThat(policy.can(administrator, capability)).isTrue();
            assertThat(policy.can(administrator, "payments.manage")).isFalse();
        }
        assertThat(policy.can(null, "payments.read")).isFalse();
    }

    @Test void activityGrantsNeverOpenUnassignedSubjectsAndInvalidScopesFailClosed() {
        var manager = actor("MANAGER");
        String grant = "reports.activity.read";
        UUID company = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        when(grants.existsByEmployeeIdAndPermissionCode(employee, grant)).thenReturn(true);
        assertThat(policy.can(manager, grant)).isFalse();
        assertThat(policy.canReadActivity(manager, company, null)).isFalse();
        assertThat(policy.canReadActivity(manager, null, user)).isFalse();
        var scoped = new BusinessAuthorization(grants, audit, UUID.randomUUID() + ":company:" + company
                + "," + employee + ":user:" + user);
        assertThat(scoped.canReadActivity(manager, company, null)).isFalse();
        assertThat(scoped.canReadActivity(manager, company, user)).isFalse();
        assertThat(scoped.canReadActivity(manager, null, user)).isTrue();
        assertThat(scoped.canReadActivity(actor("SUPER_ADMIN"), null, null)).isFalse();
        assertThat(scoped.canReadActivity(null, null, user)).isFalse();
        for (String invalid : Set.of("*", employee + ":company:*", employee + ":unknown:" + user,
                employee + ":company:1-1-1-1-1", employee + ":user:" + user + ","))
            assertThatThrownBy(() -> new BusinessAuthorization(grants, audit, invalid))
                    .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void reviewQueuesOpenOneByOneWithTheirOwnReadPermission() {
        for (var role : Set.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR"))
            assertThat(policy.reviewQueues(actor(role))).containsExactly("FRAUD", "MERCHANTS", "SANCTIONS", "TICKETS");
        var manager = actor("MANAGER");
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "tickets.read")).thenReturn(true);
        assertThat(policy.reviewQueues(manager)).containsExactly("TICKETS");
        assertThat(policy.canReadReviews(manager)).isTrue();
        verifyNoInteractions(audit);
        when(grants.existsByEmployeeIdAndPermissionCode(employee, "tickets.read")).thenReturn(false);
        assertThat(policy.canReadReviews(manager)).isFalse();
        verify(audit).record(employee.toString(), null, "BUSINESS_ACCESS", "DENIED", "reports.reviews");
        assertThat(policy.canReadReviews(null)).isFalse();
    }

    private Authentication actor(String role) {
        var principal = new BackofficePrincipal(employee, "employee@example.test", "Employee", Set.of(role), Instant.now(), "127.0.0.1");
        return UsernamePasswordAuthenticationToken.authenticated(principal, "not-forwarded", java.util.List.of());
    }
}
