package ua.obs.backoffice.web;

import org.springframework.http.HttpStatus;
import ua.obs.backoffice.web.response.ChangeRequestResponse;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.change.ChangeKind;
import jakarta.validation.Valid;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.AccountManagement;
import ua.obs.backoffice.web.mapper.AccountMapper;
import ua.obs.backoffice.web.request.AccountPolicyReplacementRequest;
import ua.obs.backoffice.web.response.AccountPageResponse;
import ua.obs.backoffice.web.response.AccountPolicyResponse;
import ua.obs.backoffice.web.response.UserAccountPolicyResponse;

@RestController
@RequestMapping("/api/backoffice/v1/companies/{clientId}")
public class CompanyAccountController {
    private final AccountManagement accounts;
    private final BusinessAudit audit;
    private final ChangeRequests changes;

    public CompanyAccountController(AccountManagement accounts, BusinessAudit audit, ChangeRequests changes) {
        this.accounts = accounts;
        this.audit = audit;
        this.changes = changes;
    }

    @GetMapping("/accounts")
    @PreAuthorize("@businessAuthorization.can(authentication, 'account.limits.read')")
    public AccountPageResponse list(@PathVariable UUID clientId, @RequestParam(defaultValue = "50") int pageSize,
                                    @RequestParam(defaultValue = "") String pageToken) {
        return AccountMapper.toResponse(audit.execute("COMPANY_ACCOUNTS_READ", "account:" + clientId,
                () -> accounts.list(clientId, pageSize, pageToken)));
    }

    @GetMapping("/account-policy")
    @PreAuthorize("@businessAuthorization.can(authentication, 'account.limits.read')")
    public AccountPolicyResponse policy(@PathVariable UUID clientId) {
        return AccountMapper.toResponse(audit.execute("COMPANY_ACCOUNT_POLICY_READ", "account:" + clientId, () -> accounts.policy(clientId)));
    }

    @GetMapping("/users/{userId}/account-policy")
    @PreAuthorize("@businessAuthorization.can(authentication, 'account.limits.read')")
    public UserAccountPolicyResponse userPolicy(@PathVariable UUID clientId, @PathVariable UUID userId) {
        return AccountMapper.toResponse(audit.execute("USER_ACCOUNT_POLICY_READ", "account:" + clientId + ":user:" + userId,
                () -> accounts.userPolicy(clientId, userId)));
    }

    @PutMapping("/account-policy")
    @PreAuthorize("@businessAuthorization.can(authentication, 'account.limits.manage')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ChangeRequestResponse replace(@PathVariable UUID clientId, @RequestHeader("Idempotency-Key") String key,
                                         @Valid @RequestBody AccountPolicyReplacementRequest request) {
        return changes.submit(ChangeKind.ACCOUNT_POLICY_REPLACE, clientId.toString(), null, request, key);
    }
}
