package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.FraudControlGateway;
import ua.obs.backoffice.web.mapper.FraudMapper;
import ua.obs.backoffice.web.request.FraudBlockRequest;
import ua.obs.backoffice.web.request.FraudBlockSearchRequest;
import ua.obs.backoffice.web.request.FraudCaseRequest;
import ua.obs.backoffice.web.request.FraudDecisionLabelRequest;
import ua.obs.backoffice.web.request.FraudReviewResolutionRequest;
import ua.obs.backoffice.web.response.FraudBlockPageResponse;
import ua.obs.backoffice.web.response.FraudBlockResponse;
import ua.obs.backoffice.web.response.PaymentReviewPageResponse;
import ua.obs.backoffice.web.response.PaymentReviewResponse;

/**
 * The security team's anti-fraud desk: blocks and watchlists, the queue of held payments, and decision labels.
 * Privileged readers may look; only SECURITY may act. Watchlist numbers travel in bodies, never in URLs or audit.
 */
@RestController
@RequestMapping("/api/backoffice/v1/fraud")
public class FraudController {
    private final FraudControlGateway fraud;
    private final BusinessAudit audit;

    public FraudController(FraudControlGateway fraud, BusinessAudit audit) {
        this.fraud = fraud;
        this.audit = audit;
    }

    @GetMapping("/blocks")
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.read')")
    public FraudBlockPageResponse blocks(@RequestParam(required = false) UUID userId,
                                         @RequestParam(required = false) @Size(max = 45) String clientIp,
                                         @RequestParam(defaultValue = "false") boolean includeInactive,
                                         @RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize,
                                         @RequestParam(defaultValue = "") @Size(max = 64) String pageToken) {
        return FraudMapper.toResponse(audit.execute("FRAUD_BLOCKS_READ", userId == null ? "fraud:blocks" : "fraud:blocks:user:" + userId,
                () -> fraud.listBlocks(userId, clientIp, null, includeInactive, pageSize, pageToken)));
    }

    @PostMapping("/blocks/search")
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.read')")
    public FraudBlockPageResponse search(@Valid @RequestBody FraudBlockSearchRequest request) {
        var counterparty = FraudMapper.toProto(request.counterparty());
        return FraudMapper.toResponse(audit.execute("FRAUD_WATCHLIST_SEARCH", "fraud:watchlist:" + request.counterparty().kind(),
                () -> fraud.listBlocks(null, null, counterparty, Boolean.TRUE.equals(request.includeInactive()),
                        request.pageSize() == null ? 50 : request.pageSize(), request.pageToken() == null ? "" : request.pageToken())));
    }

    @PostMapping("/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.manage')")
    public FraudBlockResponse place(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody FraudBlockRequest request) {
        var proto = FraudMapper.toProto(request);
        return FraudMapper.toResponse(audit.execute("FRAUD_BLOCK_PLACE", "fraud:blocks:" + proto.getSubjectCase().name().toLowerCase(Locale.ROOT),
                () -> fraud.placeBlock(key, proto)));
    }

    @PostMapping("/blocks/{blockId}/lift")
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.manage')")
    public FraudBlockResponse lift(@PathVariable UUID blockId, @Valid @RequestBody FraudCaseRequest request) {
        return FraudMapper.toResponse(audit.execute("FRAUD_BLOCK_LIFT", "fraud:block:" + blockId,
                () -> fraud.liftBlock(blockId, request.caseReference())));
    }

    @GetMapping("/payment-reviews")
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.read')")
    public PaymentReviewPageResponse reviews(@RequestParam(defaultValue = "false") boolean includeClosed,
                                             @RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize,
                                             @RequestParam(defaultValue = "") @Size(max = 64) String pageToken) {
        return FraudMapper.toResponse(audit.execute("FRAUD_REVIEWS_READ", "fraud:payment-reviews",
                () -> fraud.listReviews(includeClosed, pageSize, pageToken)));
    }

    @PostMapping("/payment-reviews/{assessmentId}/resolution")
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.manage')")
    public PaymentReviewResponse resolve(@PathVariable UUID assessmentId, @Valid @RequestBody FraudReviewResolutionRequest request) {
        return FraudMapper.toResponse(audit.execute("FRAUD_REVIEW_RESOLVE", "fraud:payment-review:" + assessmentId,
                () -> fraud.resolveReview(assessmentId, FraudMapper.toProto(request.outcome()), FraudMapper.toProto(request.label()),
                        request.caseReference())));
    }

    @PostMapping("/authentication-decisions/{decisionId}/labels")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@businessAuthorization.can(authentication, 'fraud.manage')")
    public void label(@PathVariable UUID decisionId, @Valid @RequestBody FraudDecisionLabelRequest request) {
        audit.run("FRAUD_DECISION_LABEL", "fraud:authentication-decision:" + decisionId,
                () -> fraud.labelDecision(decisionId, FraudMapper.toProto(request.label()), request.caseReference()));
    }
}
