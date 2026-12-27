package ua.obs.backoffice.web.mapper;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import ua.obs.antifraud.api.v1.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.FraudControlGateway;
import ua.obs.backoffice.web.request.FraudBlockRequest;
import ua.obs.backoffice.web.request.FraudCounterparty;
import ua.obs.backoffice.web.request.FraudLabel;
import ua.obs.backoffice.web.request.FraudReviewResolutionRequest;
import ua.obs.backoffice.web.response.FraudBlockPageResponse;
import ua.obs.backoffice.web.response.FraudBlockResponse;
import ua.obs.backoffice.web.response.PaymentReviewPageResponse;
import ua.obs.backoffice.web.response.PaymentReviewResponse;

public final class FraudMapper {
    private FraudMapper() { }

    public static PlaceBlockRequest toProto(FraudBlockRequest request) {
        var subject = request.subject();
        int subjects = (subject.userId() == null ? 0 : 1) + (subject.network() == null ? 0 : 1) + (subject.counterparty() == null ? 0 : 1);
        if (subjects != 1) throw FraudControlGateway.invalid();
        var proto = PlaceBlockRequest.newBuilder()
                .setEffect(BlockEffect.valueOf(request.effect().name()))
                .setExpiresAt(FraudControlGateway.timestamp(request.expiresAt())).setCaseReference(request.caseReference());
        if (subject.userId() != null) proto.setUserId(subject.userId().toString());
        if (subject.network() != null) proto.setNetwork(subject.network());
        if (subject.counterparty() != null) proto.setCounterparty(toProto(subject.counterparty()));
        return proto.build();
    }

    public static CounterpartyIdentifier toProto(FraudCounterparty counterparty) {
        return CounterpartyIdentifier.newBuilder().setKind(CounterpartyKind.valueOf(counterparty.kind().name()))
                .setValue(counterparty.value()).build();
    }

    public static ReviewOutcome toProto(FraudReviewResolutionRequest.Outcome outcome) {
        return ReviewOutcome.valueOf(outcome.name());
    }

    public static AssessmentLabel toProto(FraudLabel label) {
        return AssessmentLabel.valueOf(label.name());
    }

    public static FraudBlockPageResponse toResponse(ListBlocksResponse page) {
        return new FraudBlockPageResponse(page.getBlocksList().stream().map(FraudMapper::toResponse).toList(), emptyToNull(page.getNextPageToken()));
    }

    public static FraudBlockResponse toResponse(RiskBlock block) {
        return new FraudBlockResponse(block.getBlockId(),
                block.getSubjectCase() == RiskBlock.SubjectCase.USER_ID ? block.getUserId() : null,
                block.getSubjectCase() == RiskBlock.SubjectCase.NETWORK ? block.getNetwork() : null,
                block.getSubjectCase() == RiskBlock.SubjectCase.COUNTERPARTY ? hint(block.getCounterparty()) : null,
                block.getEffect().name(), block.getStatus().name(), block.getCaseReference(),
                emptyToNull(block.getPlacedByEmployeeId()), emptyToNull(block.getPlacedByPolicy()), instant(block.hasPlacedAt(), block.getPlacedAt()),
                instant(block.hasExpiresAt(), block.getExpiresAt()), emptyToNull(block.getLiftedByEmployeeId()),
                instant(block.hasLiftedAt(), block.getLiftedAt()), emptyToNull(block.getLiftCaseReference()));
    }

    public static PaymentReviewPageResponse toResponse(ListPaymentReviewsResponse page) {
        return new PaymentReviewPageResponse(page.getReviewsList().stream().map(FraudMapper::toResponse).toList(),
                emptyToNull(page.getNextPageToken()));
    }

    public static PaymentReviewResponse toResponse(PaymentReview review) {
        boolean resolved = review.getOutcome() != ReviewOutcome.REVIEW_OUTCOME_UNSPECIFIED;
        return new PaymentReviewResponse(review.getAssessmentId(), review.getClientId(), review.getUserId(), review.getPaymentId(),
                review.getPaymentRevision(), review.getAmountMinor(), review.getCurrency(), review.getPaymentType(),
                review.hasBeneficiaryAccount() ? hint(review.getBeneficiaryAccount()) : null,
                review.hasBeneficiaryTaxId() ? hint(review.getBeneficiaryTaxId()) : null, review.getNewBeneficiary(), review.getSignalsList(),
                instant(review.hasAssessedAt(), review.getAssessedAt()), instant(review.hasReviewDeadline(), review.getReviewDeadline()),
                review.getStatus().name(), resolved ? review.getOutcome().name() : null,
                resolved ? review.getLabel().name() : null, emptyToNull(review.getResolvedByEmployeeId()),
                instant(review.hasResolvedAt(), review.getResolvedAt()), emptyToNull(review.getCaseReference()));
    }

    private static FraudBlockResponse.CounterpartyHint hint(CounterpartyHint hint) {
        return new FraudBlockResponse.CounterpartyHint(hint.getKind().name(), hint.getHint());
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static Instant instant(boolean present, Timestamp value) {
        return present ? Instant.ofEpochSecond(value.getSeconds(), value.getNanos()) : null;
    }
}
