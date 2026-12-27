package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.UUID;
import org.springframework.stereotype.Component;
import ua.obs.acquiring.api.v1.*;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

@Component
public class AcquiringGateway {
    private final BusinessGrpcClients clients;
    public AcquiringGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public ListMerchantsResponse merchants(MerchantState state, int size, String pageToken) {
        var request = ListMerchantsRequest.newBuilder().setEmployeeId(employee()).setState(state).setPageSize(size).setPageToken(pageToken == null ? "" : pageToken).build();
        return clients.invoke("acquiring", channel -> AcquiringReviewServiceGrpc.newBlockingStub(channel).listMerchants(request));
    }
    public MerchantReview approve(UUID id, long expectedRevision, int rateBasisPoints, long fixedFeeMinor, String processingMerchantId) {
        return decide(DecideMerchantRequest.newBuilder().setMerchantId(id.toString()).setExpectedRevision(expectedRevision).setApproval(MerchantApproval.newBuilder()
                .setTariff(Tariff.newBuilder().setRateBasisPoints(rateBasisPoints).setFixedFeeMinor(fixedFeeMinor)).setProcessingMerchantId(processingMerchantId)));
    }
    public MerchantReview reject(UUID id, long expectedRevision, String code) {
        return decide(DecideMerchantRequest.newBuilder().setMerchantId(id.toString()).setExpectedRevision(expectedRevision).setRejection(MerchantRejection.newBuilder().setCode(code)));
    }
    public MerchantReview changeState(UUID id, long expectedRevision, MerchantState state, String code) {
        var request = ChangeMerchantStateRequest.newBuilder().setEmployeeId(employee()).setMerchantId(id.toString()).setExpectedRevision(expectedRevision).setState(state).setReasonCode(code).build();
        return clients.invoke("acquiring", channel -> AcquiringReviewServiceGrpc.newBlockingStub(channel).changeMerchantState(request));
    }
    private MerchantReview decide(DecideMerchantRequest.Builder decision) {
        var request = decision.setEmployeeId(employee()).build();
        return clients.invoke("acquiring", channel -> AcquiringReviewServiceGrpc.newBlockingStub(channel).decideMerchant(request));
    }
    private static String employee() { return BusinessRequestContext.employeeId().toString(); }
}
