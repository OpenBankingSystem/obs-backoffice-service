package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.compliance.api.v1.*;

@Component
public class ComplianceGateway {
    private final BusinessGrpcClients clients;
    public ComplianceGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public ListCasesResponse cases(CaseState state, UUID clientId, int size, String pageToken) {
        var request = ListCasesRequest.newBuilder().setEmployeeId(employee()).setState(state).setPageSize(size).setPageToken(pageToken == null ? "" : pageToken);
        if (clientId != null) request.setClientId(clientId.toString());
        return clients.invoke("compliance", channel -> ComplianceReviewServiceGrpc.newBlockingStub(channel).listCases(request.build()));
    }
    public Case get(UUID id) {
        var request = GetCaseRequest.newBuilder().setEmployeeId(employee()).setCaseId(id.toString()).build();
        return clients.invoke("compliance", channel -> ComplianceReviewServiceGrpc.newBlockingStub(channel).getCase(request));
    }
    public Case decide(UUID id, long expectedRevision, CaseState decision, String reason) {
        var request = DecideCaseRequest.newBuilder().setEmployeeId(employee()).setCaseId(id.toString()).setExpectedRevision(expectedRevision).setDecision(decision).setReason(reason).build();
        return clients.invoke("compliance", channel -> ComplianceReviewServiceGrpc.newBlockingStub(channel).decideCase(request));
    }
    public List<SanctionsList> lists() {
        var request = ListListsRequest.newBuilder().setEmployeeId(employee()).build();
        return clients.invoke("compliance", channel -> ComplianceReviewServiceGrpc.newBlockingStub(channel).listLists(request)).getListsList();
    }
    private static String employee() { return BusinessRequestContext.employeeId().toString(); }
}
