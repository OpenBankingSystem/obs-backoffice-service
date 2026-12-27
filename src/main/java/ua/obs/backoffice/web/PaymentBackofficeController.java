package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.PaymentBackofficeGateway;
import ua.obs.backoffice.web.mapper.PaymentMapper;
import ua.obs.backoffice.web.response.PaymentHistoryPageResponse;
import ua.obs.backoffice.web.response.PaymentPageResponse;
import ua.obs.backoffice.web.response.PaymentResponse;

@RestController
@RequestMapping("/api/backoffice/v1/payments")
@PreAuthorize("@businessAuthorization.can(authentication, 'payments.read')")
public class PaymentBackofficeController {
    private final PaymentBackofficeGateway gateway;
    private final BusinessAudit audit;

    public PaymentBackofficeController(PaymentBackofficeGateway gateway, BusinessAudit audit) {
        this.gateway = gateway;
        this.audit = audit;
    }

    @GetMapping
    public PaymentPageResponse list(@RequestParam(required = false) UUID clientId,
                                    @RequestParam(required = false) State state, @RequestParam(required = false) Type type,
                                    @RequestParam(required = false) @Pattern(regexp = "[A-Z]{3}|[0-9]{3}") String currency,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant createdFrom,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant createdTo,
                                    @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
                                    @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return PaymentMapper.toResponse(audit.execute("PAYMENTS_LIST", clientId == null ? "payments" : "client:" + clientId,
                () -> gateway.list(clientId, state == null ? null : state.name(), type == null ? null : type.name(),
                        currency, createdFrom, createdTo, page, size)));
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse read(@PathVariable UUID paymentId, @RequestParam(required = false) UUID clientId) {
        return PaymentMapper.toResponse(audit.execute("PAYMENT_READ", "payment:" + paymentId, () -> gateway.read(paymentId, clientId)));
    }

    @GetMapping("/{paymentId}/history")
    public PaymentHistoryPageResponse history(@PathVariable UUID paymentId, @RequestParam(required = false) UUID clientId,
                                              @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
                                              @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return PaymentMapper.toResponse(audit.execute("PAYMENT_HISTORY", "payment:" + paymentId,
                () -> gateway.history(paymentId, clientId, page, size)));
    }

    public enum State {DRAFT, READY, AUTHORIZED, QUEUED, SENDING, IN_BANK, EXECUTED, REJECTED, FAILED, CANCELLED, UNDER_REVIEW}

    public enum Type {DOMESTIC, INSTANT, INTERNAL, DOMESTIC_FX, SWIFT}
}
