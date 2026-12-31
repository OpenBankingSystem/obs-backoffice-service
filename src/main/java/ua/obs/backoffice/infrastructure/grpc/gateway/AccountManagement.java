package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.UUID;

import org.springframework.stereotype.Service;
import ua.obs.account.api.v1.*;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

@Service
public class AccountManagement {
    private final BusinessGrpcClients clients;

    public AccountManagement(BusinessGrpcClients clients) {
        this.clients = clients;
    }

    public AccountPage list(UUID clientId, int pageSize, String pageToken) {
        CorporateManagement.requireClientId(clientId);
        if (pageSize < 1 || pageSize > 100 || pageToken == null || pageToken.length() > 256)
            throw new BackofficeProblem(400, "INVALID_PAGE_REQUEST");
        var request = BankListAccountsRequest.newBuilder().setClientId(clientId.toString()).setPageSize(pageSize).setPageToken(pageToken).build();
        return clients.invoke("account", channel -> BackofficeAccountServiceGrpc.newBlockingStub(channel).listAccounts(request));
    }

    public ClientAccountPolicy policy(UUID clientId) {
        CorporateManagement.requireClientId(clientId);
        return clients.invoke("account", channel -> BackofficeAccountServiceGrpc.newBlockingStub(channel)
                .readClientPolicy(BankReadClientPolicyRequest.newBuilder().setClientId(clientId.toString()).build()));
    }

    public UserAccountPolicy userPolicy(UUID clientId, UUID userId) {
        CorporateManagement.requireClientId(clientId);
        if (userId == null || userId.version() != 7 || userId.variant() != 2)
            throw new BackofficeProblem(400, "INVALID_USER_ID");
        return clients.invoke("account", channel -> BackofficeAccountServiceGrpc.newBlockingStub(channel)
                .readUserPolicy(BankReadUserPolicyRequest.newBuilder().setClientId(clientId.toString()).setUserId(userId.toString()).build()));
    }

    public ClientAccountPolicy replace(UUID clientId, long revision, String key, PolicyDefinition definition) {
        var request = request(clientId, revision, key, definition);
        // Payment caps only: account access exceptions are memberships in the access service.
        return clients.invoke("account", channel -> BackofficeAccountServiceGrpc.newBlockingStub(channel).replacePolicy(request));
    }

    public static BankReplacePolicyRequest request(UUID clientId, long revision, String key, PolicyDefinition definition) {
        CorporateManagement.requireClientId(clientId);
        if (revision < 0) throw new BackofficeProblem(400, "INVALID_REVISION");
        if (definition == null) throw new BackofficeProblem(400, "INVALID_REQUEST");
        return BankReplacePolicyRequest.newBuilder().setClientId(clientId.toString()).setExpectedRevision(revision)
                .setIdempotencyKey(CorporateManagement.scopedKey(key)).setEmployeeId(BusinessRequestContext.employeeId().toString())
                .setDefinition(definition).build();
    }
}
