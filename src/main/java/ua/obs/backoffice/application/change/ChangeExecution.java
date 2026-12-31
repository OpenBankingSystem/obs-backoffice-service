package ua.obs.backoffice.application.change;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.infrastructure.grpc.gateway.SignatureMatrixGateway;
import ua.obs.backoffice.web.request.SignatureMatrixResetRequest;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.AccountManagement;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateRoleManagementGateway;
import ua.obs.backoffice.infrastructure.grpc.gateway.MembershipManagementGateway;
import ua.obs.backoffice.infrastructure.grpc.gateway.OnboardingGateway;
import ua.obs.backoffice.web.mapper.AccountMapper;
import ua.obs.backoffice.web.mapper.CorporateRoleMapper;
import ua.obs.backoffice.web.mapper.MembershipMapper;
import ua.obs.backoffice.web.mapper.OnboardingMapper;
import ua.obs.backoffice.web.request.AccountPolicyReplacementRequest;
import ua.obs.backoffice.web.request.CompanyMigrationBeginRequest;
import ua.obs.backoffice.web.request.CorporateRoleCreateRequest;
import ua.obs.backoffice.web.request.CorporateRoleReplacementRequest;
import ua.obs.backoffice.web.request.MembershipGrantRequest;
import ua.obs.backoffice.web.request.MembershipReplacementRequest;
import ua.obs.backoffice.web.request.OnboardingBeginRequest;

/** Applies an approved change through the gateway of the service that owns the data. */
@Component
class ChangeExecution {
    private final MembershipManagementGateway memberships;
    private final CorporateRoleManagementGateway roles;
    private final AccountManagement accounts;
    private final OnboardingGateway onboarding;
    private final SignatureMatrixGateway matrices;
    private final BusinessAudit audit;
    private final OwnerNotices owners;

    ChangeExecution(MembershipManagementGateway memberships, CorporateRoleManagementGateway roles, AccountManagement accounts,
            OnboardingGateway onboarding, SignatureMatrixGateway matrices, BusinessAudit audit, OwnerNotices owners) {
        this.memberships = memberships;
        this.roles = roles;
        this.accounts = accounts;
        this.onboarding = onboarding;
        this.matrices = matrices;
        this.audit = audit;
        this.owners = owners;
    }

    /** Tells the requester about a malformed change at once instead of the approver later. Contacts nobody. */
    void validate(ChangeKind kind, String company, String target, Object payload) {
        switch (kind) {
            case MEMBERSHIP_GRANT -> MembershipManagementGateway.request(company, MembershipMapper.toProto((MembershipGrantRequest) payload), "check");
            case MEMBERSHIP_REPLACE -> MembershipManagementGateway.request(company, target, MembershipMapper.toProto((MembershipReplacementRequest) payload), "check");
            case ROLE_CREATE -> CorporateRoleManagementGateway.request(company, CorporateRoleMapper.toProto((CorporateRoleCreateRequest) payload), "check");
            case ROLE_REPLACE -> CorporateRoleManagementGateway.request(company, target, CorporateRoleMapper.toProto((CorporateRoleReplacementRequest) payload), "check");
            case ACCOUNT_POLICY_REPLACE -> {
                var body = (AccountPolicyReplacementRequest) payload;
                AccountManagement.request(UUID.fromString(company), body.expectedRevision(), "check", AccountMapper.toProto(body.definition()));
            }
            case SIGNATURE_MATRIX_RESET -> SignatureMatrixGateway.request(company, ((SignatureMatrixResetRequest) payload).expectedRevision(), "check");
            case ONBOARDING_BEGIN -> OnboardingGateway.request(company, OnboardingMapper.toProto((OnboardingBeginRequest) payload), "check");
            case COMPANY_MIGRATION_BEGIN -> OnboardingGateway.request(OnboardingMapper.toProto((CompanyMigrationBeginRequest) payload), "check");
        }
    }

    /** Returns the identifier of the created or changed object. */
    String execute(ChangeKind kind, String company, String target, Object payload, String key) {
        // Read before the change: it may be the very change that removes an owner.
        List<String> notified = owners.of(company);
        String reference = switch (kind) {
            case MEMBERSHIP_GRANT -> memberships.grant(company, MembershipMapper.toProto((MembershipGrantRequest) payload), key).getProfileId();
            case MEMBERSHIP_REPLACE -> memberships.replace(company, target, MembershipMapper.toProto((MembershipReplacementRequest) payload), key).getProfileId();
            case ROLE_CREATE -> roles.create(company, CorporateRoleMapper.toProto((CorporateRoleCreateRequest) payload), key).getName();
            case ROLE_REPLACE -> roles.replace(company, target, CorporateRoleMapper.toProto((CorporateRoleReplacementRequest) payload), key).getName();
            case ACCOUNT_POLICY_REPLACE -> {
                var body = (AccountPolicyReplacementRequest) payload;
                var definition = AccountMapper.toProto(body.definition());
                yield audit.execute("COMPANY_ACCOUNT_POLICY_REPLACE", "account:" + company,
                        () -> accounts.replace(UUID.fromString(company), body.expectedRevision(), key, definition)).getClientId();
            }
            case SIGNATURE_MATRIX_RESET -> audit.execute("COMPANY_SIGNATURE_MATRIX_RESET", "signature-matrix:" + company,
                    () -> matrices.reset(company, ((SignatureMatrixResetRequest) payload).expectedRevision(), key)).getClientId();
            case ONBOARDING_BEGIN -> onboarding.begin(company, OnboardingMapper.toProto((OnboardingBeginRequest) payload), key).getOnboardingId();
            case COMPANY_MIGRATION_BEGIN -> onboarding.beginMigration(OnboardingMapper.toProto((CompanyMigrationBeginRequest) payload), key).getMigrationId();
        };
        owners.send(notified, kind, key);
        return reference;
    }
}
