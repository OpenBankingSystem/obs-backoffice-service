package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Service;
import ua.obs.access.api.v1.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

@Service
public class MembershipManagementGateway {
    private final BusinessGrpcClients clients;
    private final BusinessAudit audit;

    public MembershipManagementGateway(BusinessGrpcClients clients, BusinessAudit audit) {
        this.clients = clients;
        this.audit = audit;
    }

    public ListMembershipsResponse list(String companyId, String userId, int size, String token) {
        var builder = ListMembershipsRequest.newBuilder().setPageSize(size).setPageToken(token);
        if (!companyId.isEmpty()) builder.setLegalEntityId(CustomerRequestValidation.identifier(companyId));
        if (!userId.isEmpty()) builder.setUserId(CustomerRequestValidation.identifier(userId));
        var request = builder.build();
        return audit.execute("CUSTOMER_MEMBERSHIP_LIST", "company:" + request.getLegalEntityId() + " customer-user:" + request.getUserId(),
                () -> clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).listMemberships(request)));
    }

    public AccessMembership get(String companyId, String profileId) {
        String company = CustomerRequestValidation.identifier(companyId);
        String profile = CustomerRequestValidation.identifier(profileId);
        return audit.execute("CUSTOMER_MEMBERSHIP_READ", "company:" + company + " customer-profile:" + profile,
                () -> requireCompany(company, profile));
    }

    public AccessMembership grant(String companyId, GrantMembershipRequest body, String key) {
        companyId = CustomerRequestValidation.identifier(companyId);
        var builder = body.toBuilder();
        CustomerRequestValidation.pathValue(builder.getLegalEntityId(), companyId);
        CustomerRequestValidation.identifier(builder.getUserId());
        var request = builder.setLegalEntityId(companyId).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        return audit.execute("CUSTOMER_MEMBERSHIP_GRANT", "company:" + companyId + " customer-user:" + request.getUserId(),
                () -> clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).grantMembership(request)));
    }

    public AccessMembership replace(String companyId, String profileId, ReplaceMembershipRequest body, String key) {
        companyId = CustomerRequestValidation.identifier(companyId);
        profileId = CustomerRequestValidation.identifier(profileId);
        var builder = body.toBuilder();
        CustomerRequestValidation.pathValue(builder.getProfileId(), profileId);
        var request = builder.setProfileId(profileId).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        String company = companyId;
        return audit.execute("CUSTOMER_MEMBERSHIP_REPLACE", "company:" + companyId + " customer-profile:" + profileId, () -> {
            requireCompany(company, request.getProfileId());
            return clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).replaceMembership(request));
        });
    }

    private AccessMembership requireCompany(String companyId, String profileId) {
        companyId = CustomerRequestValidation.identifier(companyId);
        var request = GetMembershipRequest.newBuilder().setProfileId(CustomerRequestValidation.identifier(profileId)).build();
        var membership = clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).getMembership(request));
        // Membership company is immutable. A URI for company A cannot alter membership in B.
        if (!membership.getLegalEntityId().equals(companyId)) throw new BackofficeProblem(404, "RESOURCE_NOT_FOUND");
        return membership;
    }
}
