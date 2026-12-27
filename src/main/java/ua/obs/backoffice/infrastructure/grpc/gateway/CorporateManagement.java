package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.UUID;

import org.springframework.stereotype.Service;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.corporate.api.v1.*;

@Service
public class CorporateManagement {
    private final BusinessGrpcClients clients;

    public CorporateManagement(BusinessGrpcClients clients) {
        this.clients = clients;
    }

    public BrowseClientsResponse list(int pageSize, String pageToken, String kind, String state) {
        if (pageSize < 1 || pageSize > 100 || pageToken == null || pageToken.length() > 256)
            throw new BackofficeProblem(400, "INVALID_PAGE_REQUEST");
        var request = BrowseClientsRequest.newBuilder().setPageSize(pageSize).setPageToken(pageToken);
        if (kind != null) request.setKind(kind(kind));
        if (state != null) request.setState(state(state));
        return clients.invoke("corporate", channel -> CorporateClientServiceGrpc.newBlockingStub(channel).browseClients(request.build()));
    }

    public CorporateClient read(UUID clientId) {
        requireClientId(clientId);
        return clients.invoke("corporate", channel -> CorporateClientServiceGrpc.newBlockingStub(channel)
                .readClient(ReadClientRequest.newBuilder().setClientId(clientId.toString()).build()));
    }

    public CorporateClient create(String idempotencyKey, ClientDetails details) {
        if (details == null) throw invalid();
        var request = RegisterClientRequest.newBuilder().setIdempotencyKey(scopedKey(idempotencyKey)).setDetails(details);
        return clients.invoke("corporate", channel -> CorporateClientServiceGrpc.newBlockingStub(channel).registerClient(request.build()));
    }

    public CorporateClient replace(UUID clientId, long revision, String idempotencyKey, ClientDetails mutableDetails) {
        requireClientId(clientId);
        if (revision < 1 || mutableDetails == null) throw invalid();
        // Identity fields always come from Corporate, never from the submitted details.
        if (mutableDetails.getKind() != ClientKind.CLIENT_KIND_UNSPECIFIED || mutableDetails.hasIdentifier()
                || mutableDetails.hasBankReference())
            throw new BackofficeProblem(400, "IMMUTABLE_COMPANY_FIELD");
        String key = scopedKey(idempotencyKey);
        return clients.invoke("corporate", channel -> {
            var stub = CorporateClientServiceGrpc.newBlockingStub(channel);
            var current = stub.readClient(ReadClientRequest.newBuilder().setClientId(clientId.toString()).build());
            var original = current.getDetails();
            var replacement = mutableDetails.toBuilder()
                    .setKind(original.getKind()).setIdentifier(original.getIdentifier()).setBankReference(original.getBankReference());
            var request = ReplaceClientDetailsRequest.newBuilder().setClientId(clientId.toString())
                    .setExpectedRevision(revision).setIdempotencyKey(key).setDetails(replacement).build();
            return stub.replaceClientDetails(request);
        });
    }

    public CorporateClient changeState(UUID clientId, long revision, String idempotencyKey, String state) {
        requireClientId(clientId);
        if (revision < 1) throw invalid();
        var request = ChangeClientStateRequest.newBuilder().setClientId(clientId.toString()).setExpectedRevision(revision)
                .setIdempotencyKey(scopedKey(idempotencyKey)).setState(state(state)).build();
        return clients.invoke("corporate", channel -> CorporateClientServiceGrpc.newBlockingStub(channel).changeClientState(request));
    }

    static void requireClientId(UUID value) {
        if (value == null || value.variant() != 2 || value.version() != 7)
            throw new BackofficeProblem(400, "INVALID_COMPANY_ID");
    }

    public static String scopedKey(String key) {
        return BusinessRequestContext.idempotencyKey(key);
    }

    private static ClientKind kind(String value) {
        try {
            var result = ClientKind.valueOf(value.startsWith("CLIENT_KIND_") ? value : "CLIENT_KIND_" + value);
            if (result == ClientKind.CLIENT_KIND_UNSPECIFIED || result == ClientKind.UNRECOGNIZED) throw invalid();
            return result;
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
    }

    private static ClientState state(String value) {
        try {
            var result = ClientState.valueOf(value.startsWith("CLIENT_STATE_") ? value : "CLIENT_STATE_" + value);
            if (result == ClientState.CLIENT_STATE_UNSPECIFIED || result == ClientState.UNRECOGNIZED) throw invalid();
            return result;
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw invalid();
        }
    }

    private static BackofficeProblem invalid() {
        return new BackofficeProblem(400, "INVALID_REQUEST");
    }
}
