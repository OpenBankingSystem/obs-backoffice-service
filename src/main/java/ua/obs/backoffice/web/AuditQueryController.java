package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.AuditQueryGateway;
import ua.obs.backoffice.web.mapper.AuditQueryMapper;
import ua.obs.backoffice.web.request.AuditAggregationRequest;
import ua.obs.backoffice.web.request.AuditEventSearchRequest;
import ua.obs.backoffice.web.response.AuditAggregationResponse;
import ua.obs.backoffice.web.response.AuditEventPageResponse;

@RestController
@RequestMapping(value = "/api/backoffice/v1/audit/events", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuditQueryController {
    private final AuditQueryGateway queries;
    private final BusinessAudit audit;
    public AuditQueryController(AuditQueryGateway queries, BusinessAudit audit) { this.queries = queries; this.audit = audit; }

    @PostMapping("/search")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'SECURITY', 'REGULATOR')")
    public AuditEventPageResponse search(@Valid @RequestBody AuditEventSearchRequest request) {
        var filter = AuditQueryMapper.filter(request.filter());
        return AuditQueryMapper.response(audit.execute("AUDIT_EVENTS_SEARCH", "audit:events",
                () -> queries.search(filter, request.size(), request.pageToken())));
    }

    @PostMapping("/aggregate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'SECURITY', 'REGULATOR')")
    public AuditAggregationResponse aggregate(@Valid @RequestBody AuditAggregationRequest request) {
        var filter = AuditQueryMapper.filter(request.filter());
        var groups = AuditQueryMapper.groups(request.groupBy());
        return AuditQueryMapper.response(audit.execute("AUDIT_EVENTS_AGGREGATE", "audit:events",
                () -> queries.aggregate(filter, groups, request.limit())));
    }
}
