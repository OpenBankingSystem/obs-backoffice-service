package ua.obs.backoffice.application.change;

import ua.obs.backoffice.web.request.AccountPolicyReplacementRequest;
import ua.obs.backoffice.web.request.CompanyMigrationBeginRequest;
import ua.obs.backoffice.web.request.CorporateRoleCreateRequest;
import ua.obs.backoffice.web.request.CorporateRoleReplacementRequest;
import ua.obs.backoffice.web.request.MembershipGrantRequest;
import ua.obs.backoffice.web.request.MembershipReplacementRequest;
import ua.obs.backoffice.web.request.OnboardingBeginRequest;
import ua.obs.backoffice.web.request.SignatureMatrixResetRequest;

/** Changes that can give somebody control of a customer company. */
public enum ChangeKind {
    MEMBERSHIP_GRANT("corporate.memberships", MembershipGrantRequest.class),
    MEMBERSHIP_REPLACE("corporate.memberships", MembershipReplacementRequest.class),
    ROLE_CREATE("corporate.roles", CorporateRoleCreateRequest.class),
    ROLE_REPLACE("corporate.roles", CorporateRoleReplacementRequest.class),
    ACCOUNT_POLICY_REPLACE("account.limits", AccountPolicyReplacementRequest.class),
    SIGNATURE_MATRIX_RESET("corporate.memberships", SignatureMatrixResetRequest.class),
    ONBOARDING_BEGIN("onboarding", OnboardingBeginRequest.class),
    COMPANY_MIGRATION_BEGIN("onboarding", CompanyMigrationBeginRequest.class);

    private final String area;
    private final Class<?> payload;

    ChangeKind(String area, Class<?> payload) {
        this.area = area;
        this.payload = payload;
    }

    public String readCapability() { return area + ".read"; }
    public String manageCapability() { return area + ".manage"; }
    Class<?> payload() { return payload; }
}
