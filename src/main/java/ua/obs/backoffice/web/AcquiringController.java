package ua.obs.backoffice.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.acquiring.api.v1.MerchantReview;
import ua.obs.acquiring.api.v1.MerchantState;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.AcquiringGateway;

/** Shops that companies want to accept cards in. The bank sets the tariff and may stop a shop. */
@RestController
@RequestMapping("/api/backoffice/v1/acquiring/merchants")
public class AcquiringController {
    private static final String CODE = "[A-Z][A-Z0-9_]{1,63}";
    public enum State { SUBMITTED, ACTIVE, SUSPENDED, REJECTED, CLOSED }
    public enum NewState { ACTIVE, SUSPENDED, CLOSED }
    public record Approval(@NotNull @Positive Long expectedRevision, @NotNull @Min(0) @Max(10_000) Integer rateBasisPoints, @NotNull @PositiveOrZero Long fixedFeeMinor,
            @NotNull @Pattern(regexp = "[A-Za-z0-9._:-]{1,64}") String processingMerchantId) { }
    public record Rejection(@NotNull @Positive Long expectedRevision, @NotNull @Pattern(regexp = CODE) String reasonCode) { }
    public record StateChange(@NotNull @Positive Long expectedRevision, @NotNull NewState state, @NotNull @Pattern(regexp = CODE) String reasonCode) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MerchantView(String id, String clientId, State state, long revision, String channel, String name, String mcc, String siteUrl, String address, String settlementIban, Integer rateBasisPoints, Long fixedFeeMinor,
            String processingMerchantId, String reasonCode, Instant updatedAt) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MerchantPage(List<MerchantView> merchants, String nextPageToken) { }
    private final AcquiringGateway gateway;
    private final BusinessAudit audit;
    public AcquiringController(AcquiringGateway gateway, BusinessAudit audit) { this.gateway = gateway; this.audit = audit; }

    @GetMapping @PreAuthorize("@businessAuthorization.can(authentication, 'acquiring.read')")
    public ResponseEntity<MerchantPage> list(@RequestParam(defaultValue = "SUBMITTED") State state, @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size, @RequestParam(required = false) @Size(max = 64) String pageToken) {
        var page = audit.execute("ACQUIRING_MERCHANTS_READ", "state:" + state, () -> gateway.merchants(MerchantState.valueOf("MERCHANT_STATE_" + state), size, pageToken));
        return ok(new MerchantPage(page.getMerchantsList().stream().map(AcquiringController::view).toList(), text(page.getNextPageToken())));
    }
    @PostMapping("/{id}/approve") @PreAuthorize("@businessAuthorization.can(authentication, 'acquiring.manage')")
    public ResponseEntity<MerchantView> approve(@PathVariable UUID id, @Valid @RequestBody Approval request) {
        return ok(view(audit.execute("ACQUIRING_MERCHANT_APPROVE", "merchant:" + id, () -> gateway.approve(id, request.expectedRevision(), request.rateBasisPoints(), request.fixedFeeMinor(), request.processingMerchantId()))));
    }
    @PostMapping("/{id}/reject") @PreAuthorize("@businessAuthorization.can(authentication, 'acquiring.manage')")
    public ResponseEntity<MerchantView> reject(@PathVariable UUID id, @Valid @RequestBody Rejection request) {
        return ok(view(audit.execute("ACQUIRING_MERCHANT_REJECT", "merchant:" + id + " reason:" + request.reasonCode(), () -> gateway.reject(id, request.expectedRevision(), request.reasonCode()))));
    }
    @PostMapping("/{id}/state") @PreAuthorize("@businessAuthorization.can(authentication, 'acquiring.manage')")
    public ResponseEntity<MerchantView> change(@PathVariable UUID id, @Valid @RequestBody StateChange request) {
        return ok(view(audit.execute("ACQUIRING_MERCHANT_STATE", "merchant:" + id + " state:" + request.state() + " reason:" + request.reasonCode(),
                () -> gateway.changeState(id, request.expectedRevision(), MerchantState.valueOf("MERCHANT_STATE_" + request.state()), request.reasonCode()))));
    }

    private static <T> ResponseEntity<T> ok(T body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body); }
    private static MerchantView view(MerchantReview m) {
        return new MerchantView(m.getMerchantId(), m.getClientId(), State.valueOf(m.getState().name().substring("MERCHANT_STATE_".length())), m.getRevision(), m.getChannel().name().substring("CHANNEL_".length()), m.getName(), m.getMcc(),
                text(m.getSiteUrl()), text(m.getAddress()), m.getSettlementIban(), m.hasTariff() ? m.getTariff().getRateBasisPoints() : null, m.hasTariff() ? m.getTariff().getFixedFeeMinor() : null, text(m.getProcessingMerchantId()),
                text(m.getDecisionCode()), Instant.ofEpochSecond(m.getUpdatedAt().getSeconds(), m.getUpdatedAt().getNanos()));
    }
    private static String text(String value) { return value.isEmpty() ? null : value; }
}
