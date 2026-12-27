package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ua.obs.account.api.v1.AccountPage;
import ua.obs.account.api.v1.ClientAccountPolicy;
import ua.obs.access.api.v1.ListMembershipsResponse;
import ua.obs.access.api.v1.ListRolesResponse;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.gateway.*;
import ua.obs.backoffice.infrastructure.http.*;
import ua.obs.backoffice.infrastructure.security.*;
import ua.obs.backoffice.web.model.CardModels;
import ua.obs.corporate.api.v1.CorporateClient;
import ua.obs.payment.api.v1.PaymentPage;

class CompanyOverviewControllerTest {
    static final UUID CLIENT = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID EMPLOYEE = UUID.randomUUID();
    final CorporateManagement corporate = mock(CorporateManagement.class);
    final AccountManagement accounts = mock(AccountManagement.class);
    final MembershipManagementGateway memberships = mock(MembershipManagementGateway.class);
    final CorporateRoleManagementGateway roles = mock(CorporateRoleManagementGateway.class);
    final PaymentBackofficeGateway payments = mock(PaymentBackofficeGateway.class);
    final CardManagementGateway cards = mock(CardManagementGateway.class);
    final PayrollManagementGateway payroll = mock(PayrollManagementGateway.class);
    final BusinessAuthorization access = mock(BusinessAuthorization.class);
    final BusinessAudit audit = mock(BusinessAudit.class);
    final CompanyOverviewController controller = new CompanyOverviewController(corporate, accounts, memberships, roles,
            payments, cards, payroll, access, audit, Clock.fixed(Instant.parse("2026-10-13T00:00:00Z"), ZoneOffset.UTC));

    @BeforeEach void setup() {
        var principal = new BackofficePrincipal(EMPLOYEE, "employee@example.test", "Employee", Set.of("ADMIN"), Instant.now(), "127.0.0.1");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, "not-forwarded", List.of()));
        when(corporate.read(CLIENT)).thenReturn(CorporateClient.newBuilder().setClientId(CLIENT.toString()).build());
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void partialDependencyFailureRetainsCompanyAndOtherScopedSectionsWithVerifiedActorOnWorkerThreads() {
        when(access.can(any(), anyString())).thenReturn(true);
        when(accounts.list(CLIENT,20,"")).thenAnswer(call -> {
            assertThat(BusinessRequestContext.employeeId()).isEqualTo(EMPLOYEE);
            return AccountPage.getDefaultInstance();
        });
        when(accounts.policy(CLIENT)).thenReturn(ClientAccountPolicy.getDefaultInstance());
        when(memberships.list(CLIENT.toString(),"",20,"")).thenReturn(ListMembershipsResponse.getDefaultInstance());
        when(roles.list(CLIENT.toString(),20,"")).thenReturn(ListRolesResponse.getDefaultInstance());
        when(payments.list(CLIENT,null,null,null,null,null,0,20)).thenReturn(PaymentPage.getDefaultInstance());
        when(cards.list(CLIENT,null,20,"")).thenThrow(new BackofficeProblem(503,"UPSTREAM_UNAVAILABLE"));
        when(payroll.projects(CLIENT,20,0)).thenReturn(List.of());
        var result = controller.overview(CLIENT);
        assertThat(result.company().clientId()).isEqualTo(CLIENT.toString());
        assertThat(result.accounts().status()).isEqualTo("AVAILABLE");
        assertThat(result.payments().status()).isEqualTo("AVAILABLE");
        assertThat(result.cards().status()).isEqualTo("UNAVAILABLE");
        assertThat(result.cards().code()).isEqualTo("UPSTREAM_UNAVAILABLE");
        assertThat(result.cards().data()).isNull();
        assertThat(result.payrollProjects().status()).isEqualTo("AVAILABLE");
        assertThat(BusinessRequestContext.employeeId()).isEqualTo(EMPLOYEE);
    }

    @Test void absentGrantsNeverTriggerUnauthorizedOwnerQueriesOrPretendAnEmptyDomainIsComplete() {
        when(access.can(any(), anyString())).thenReturn(false);
        var result = controller.overview(CLIENT);
        assertThat(result.accounts().status()).isEqualTo("FORBIDDEN");
        assertThat(result.memberships().data()).isNull();
        assertThat(result.cards().code()).isEqualTo("ACCESS_DENIED");
        verifyNoInteractions(accounts,memberships,roles,payments,cards,payroll);
    }

    @Test void companyLookupFailureDoesNotLeakOtherCompanyResources() {
        when(corporate.read(CLIENT)).thenThrow(new BackofficeProblem(404,"RESOURCE_NOT_FOUND"));
        assertThatThrownBy(() -> controller.overview(CLIENT)).isInstanceOf(BackofficeProblem.class);
        verifyNoInteractions(accounts,memberships,roles,payments,cards,payroll);
    }
}
