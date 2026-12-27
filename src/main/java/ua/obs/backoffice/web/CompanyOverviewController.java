package ua.obs.backoffice.web;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutor;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.gateway.*;
import ua.obs.backoffice.infrastructure.http.CardManagementGateway;
import ua.obs.backoffice.infrastructure.http.PayrollManagementGateway;
import ua.obs.backoffice.infrastructure.security.BusinessAuthorization;
import ua.obs.backoffice.web.mapper.*;
import ua.obs.backoffice.web.response.CompanyOverviewResponse;
import ua.obs.backoffice.web.response.CompanyOverviewResponse.Section;

@RestController
@RequestMapping("/api/backoffice/v1/companies/{clientId}/overview")
@PreAuthorize("@businessAuthorization.can(authentication, 'corporate.clients.read')")
public class CompanyOverviewController {
    private final CorporateManagement corporate;
    private final AccountManagement accounts;
    private final MembershipManagementGateway memberships;
    private final CorporateRoleManagementGateway roles;
    private final PaymentBackofficeGateway payments;
    private final CardManagementGateway cards;
    private final PayrollManagementGateway payroll;
    private final BusinessAuthorization access;
    private final BusinessAudit audit;
    private final Clock clock;
    public CompanyOverviewController(CorporateManagement corporate, AccountManagement accounts,
            MembershipManagementGateway memberships, CorporateRoleManagementGateway roles,
            PaymentBackofficeGateway payments, CardManagementGateway cards, PayrollManagementGateway payroll, BusinessAuthorization access,
            BusinessAudit audit, Clock clock) {
        this.corporate=corporate; this.accounts=accounts; this.memberships=memberships; this.roles=roles;
        this.payments=payments; this.cards=cards; this.payroll=payroll; this.access=access; this.audit=audit; this.clock=clock;
    }
    @GetMapping
    public CompanyOverviewResponse overview(@PathVariable UUID clientId) {
        var company = CompanyMapper.toResponse(audit.execute("COMPANY_OVERVIEW_READ", "client:" + clientId,
                () -> corporate.read(clientId)));
        // Each task carries the verified employee; authorization happens on the request thread before any call.
        Authentication actor = SecurityContextHolder.getContext().getAuthentication();
        boolean accountRead = access.can(actor, "account.limits.read");
        boolean memberRead = access.can(actor, "corporate.memberships.read");
        boolean roleRead = access.can(actor, "corporate.roles.read");
        boolean paymentRead = access.can(actor, "payments.read");
        boolean cardRead = access.can(actor, "cards.read");
        boolean payrollRead = access.can(actor, "payroll.read");
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            Executor executor = new DelegatingSecurityContextExecutor(threads, SecurityContextHolder.getContext());
            var accountPage = section(accountRead, executor, () -> AccountMapper.toResponse(
                    audit.execute("COMPANY_ACCOUNTS_READ", "client:" + clientId, () -> accounts.list(clientId, 20, ""))));
            var policy = section(accountRead, executor, () -> AccountMapper.toResponse(
                    audit.execute("COMPANY_ACCOUNT_POLICY_READ", "client:" + clientId, () -> accounts.policy(clientId))));
            var memberPage = section(memberRead, executor, () -> MembershipMapper.toResponse(memberships.list(clientId.toString(), "", 20, "")));
            var rolePage = section(roleRead, executor, () -> CorporateRoleMapper.toResponse(roles.list(clientId.toString(), 20, "")));
            var paymentPage = section(paymentRead, executor, () -> PaymentMapper.toResponse(
                    audit.execute("PAYMENTS_LIST", "client:" + clientId, () -> payments.list(clientId, null, null, null, null, null, 0, 20))));
            var cardPage = section(cardRead, executor, () -> audit.execute("CARDS_LIST", "client:" + clientId, () -> cards.list(clientId, null, 20, "")));
            var payrollProjects = section(payrollRead, executor, () -> payroll.projects(clientId, 20, 0));
            return new CompanyOverviewResponse(company, clock.instant(), accountPage.join(), policy.join(),
                    memberPage.join(), rolePage.join(), paymentPage.join(), cardPage.join(), payrollProjects.join());
        }
    }
    private static <T> CompletableFuture<Section<T>> section(boolean allowed, Executor executor, Supplier<T> operation) {
        if (!allowed) return CompletableFuture.completedFuture(Section.denied());
        return CompletableFuture.supplyAsync(() -> {
            try { return Section.ready(operation.get()); }
            catch (BackofficeProblem failure) { return Section.failed(failure.code()); }
            catch (RuntimeException failure) { return Section.failed("UPSTREAM_UNAVAILABLE"); }
        }, executor);
    }
}
