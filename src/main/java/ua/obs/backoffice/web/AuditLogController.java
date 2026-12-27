package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.web.response.AuditRecordResponse;
import ua.obs.backoffice.web.response.PageResponse;

@RestController
@RequestMapping(value = "/api/backoffice/v1/audit-log", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuditLogController {
    private final AuditTrail auditTrail;

    public AuditLogController(AuditTrail auditTrail) {
        this.auditTrail = auditTrail;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'SECURITY', 'REGULATOR')")
    public PageResponse<AuditRecordResponse> search(
            @RequestParam(required = false) UUID employeeId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = auditTrail.search(employeeId, action, from, to, PageRequest.of(page, size));
        return PageResponse.from(result, AuditRecordResponse::from);
    }
}
