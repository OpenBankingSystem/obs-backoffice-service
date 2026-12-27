package ua.obs.backoffice.infrastructure.grpc.gateway;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ua.obs.antifraud.api.v1.*;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

/**
 * Anti-fraud risk controls for the security team. Anti-fraud owns the blocks and reviews; this gateway only
 * forwards the authenticated employee's requests. Watchlist identifiers pass through and are never stored here.
 */
@Component
public class FraudControlGateway {
    private final BusinessGrpcClients clients;

    public FraudControlGateway(BusinessGrpcClients clients) {
        this.clients = clients;
    }

    public ListBlocksResponse listBlocks(UUID userId, String clientIp, CounterpartyIdentifier counterparty, boolean includeInactive,
            int pageSize, String pageToken) {
        page(pageSize, pageToken);
        var request = ListBlocksRequest.newBuilder().setEmployeeId(employee()).setIncludeInactive(includeInactive).setPageSize(pageSize)
                .setPageToken(pageToken);
        int filters = (userId == null ? 0 : 1) + (clientIp == null ? 0 : 1) + (counterparty == null ? 0 : 1);
        if (filters > 1) throw invalid();
        if (userId != null) request.setUserId(userId.toString());
        if (clientIp != null) request.setClientIp(clientIp);
        if (counterparty != null) request.setCounterparty(counterparty);
        return clients.invoke("fraud", channel -> RiskControlServiceGrpc.newBlockingStub(channel).listBlocks(request.build()));
    }

    public RiskBlock placeBlock(String idempotencyKey, PlaceBlockRequest subjectAndEffect) {
        var request = subjectAndEffect.toBuilder().setIdempotencyKey(BusinessRequestContext.idempotencyKey(idempotencyKey))
                .setEmployeeId(employee()).build();
        if (request.getSubjectCase() == PlaceBlockRequest.SubjectCase.SUBJECT_NOT_SET) throw invalid();
        return clients.invoke("fraud", channel -> RiskControlServiceGrpc.newBlockingStub(channel).placeBlock(request));
    }

    public RiskBlock liftBlock(UUID blockId, String caseReference) {
        if (blockId == null) throw invalid();
        var request = LiftBlockRequest.newBuilder().setBlockId(blockId.toString()).setEmployeeId(employee()).setCaseReference(text(caseReference))
                .build();
        return clients.invoke("fraud", channel -> RiskControlServiceGrpc.newBlockingStub(channel).liftBlock(request));
    }

    public ListPaymentReviewsResponse listReviews(boolean includeClosed, int pageSize, String pageToken) {
        page(pageSize, pageToken);
        var request = ListPaymentReviewsRequest.newBuilder().setEmployeeId(employee()).setIncludeClosed(includeClosed).setPageSize(pageSize)
                .setPageToken(pageToken).build();
        return clients.invoke("fraud", channel -> RiskControlServiceGrpc.newBlockingStub(channel).listPaymentReviews(request));
    }

    public PaymentReview resolveReview(UUID assessmentId, ReviewOutcome outcome, AssessmentLabel label, String caseReference) {
        if (assessmentId == null) throw invalid();
        var request = ResolvePaymentReviewRequest.newBuilder().setAssessmentId(assessmentId.toString()).setEmployeeId(employee())
                .setOutcome(outcome).setLabel(label).setCaseReference(text(caseReference)).build();
        return clients.invoke("fraud", channel -> RiskControlServiceGrpc.newBlockingStub(channel).resolvePaymentReview(request));
    }

    public void labelDecision(UUID decisionId, AssessmentLabel label, String caseReference) {
        if (decisionId == null) throw invalid();
        var request = LabelAuthenticationDecisionRequest.newBuilder().setDecisionId(decisionId.toString()).setEmployeeId(employee())
                .setLabel(label).setCaseReference(text(caseReference)).build();
        clients.invoke("fraud", channel -> RiskControlServiceGrpc.newBlockingStub(channel).labelAuthenticationDecision(request));
    }

    public static Timestamp timestamp(Instant value) {
        if (value == null || value.getEpochSecond() < -62135596800L || value.getEpochSecond() > 253402300799L) throw invalid();
        return Timestamp.newBuilder().setSeconds(value.getEpochSecond()).setNanos(value.getNano()).build();
    }

    private static String employee() {
        return BusinessRequestContext.employeeId().toString();
    }

    private static String text(String value) {
        if (value == null || value.isBlank() || value.length() > 128) throw invalid();
        return value;
    }

    private static void page(int pageSize, String pageToken) {
        if (pageSize < 1 || pageSize > 100 || pageToken == null || pageToken.length() > 64) throw invalid();
    }

    public static BackofficeProblem invalid() {
        return new BackofficeProblem(400, "INVALID_FRAUD_REQUEST");
    }
}
