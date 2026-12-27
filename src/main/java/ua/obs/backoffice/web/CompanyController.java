package ua.obs.backoffice.web;

import jakarta.validation.Valid;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateManagement;
import ua.obs.backoffice.web.mapper.CompanyMapper;
import ua.obs.backoffice.web.model.CompanyDetails;
import ua.obs.backoffice.web.request.CompanyDetailsReplacementRequest;
import ua.obs.backoffice.web.request.CompanyStateChangeRequest;
import ua.obs.backoffice.web.response.CompanyPageResponse;
import ua.obs.backoffice.web.response.CompanyResponse;

@RestController
@RequestMapping("/api/backoffice/v1/companies")
public class CompanyController {
    private final CorporateManagement corporate;
    private final BusinessAudit audit;

    public CompanyController(CorporateManagement corporate, BusinessAudit audit) {
        this.corporate = corporate;
        this.audit = audit;
    }

    @GetMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.clients.read')")
    public CompanyPageResponse list(@RequestParam(defaultValue = "50") int pageSize, @RequestParam(defaultValue = "") String pageToken,
                                    @RequestParam(required = false) String kind, @RequestParam(required = false) String state) {
        return CompanyMapper.toResponse(audit.execute("COMPANIES_READ", "corporate:companies",
                () -> corporate.list(pageSize, pageToken, kind, state)));
    }

    @GetMapping("/{clientId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.clients.read')")
    public CompanyResponse read(@PathVariable UUID clientId) {
        return CompanyMapper.toResponse(audit.execute("COMPANY_READ", "corporate:" + clientId, () -> corporate.read(clientId)));
    }

    @PostMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.clients.manage')")
    public CompanyResponse create(@RequestHeader("Idempotency-Key") String key, @RequestBody CompanyDetails details) {
        var proto = CompanyMapper.toProto(details);
        return CompanyMapper.toResponse(audit.execute("COMPANY_CREATE", "corporate:companies", () -> corporate.create(key, proto)));
    }

    @PutMapping("/{clientId}/details")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.clients.manage')")
    public CompanyResponse replace(@PathVariable UUID clientId, @RequestHeader("Idempotency-Key") String key,
                                   @Valid @RequestBody CompanyDetailsReplacementRequest request) {
        var details = CompanyMapper.toProto(request.details());
        return CompanyMapper.toResponse(audit.execute("COMPANY_DETAILS_REPLACE", "corporate:" + clientId,
                () -> corporate.replace(clientId, request.expectedRevision(), key, details)));
    }

    @PutMapping("/{clientId}/state")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.clients.manage')")
    public CompanyResponse state(@PathVariable UUID clientId, @RequestHeader("Idempotency-Key") String key,
                                 @Valid @RequestBody CompanyStateChangeRequest request) {
        return CompanyMapper.toResponse(audit.execute("COMPANY_STATE_CHANGE", "corporate:" + clientId,
                () -> corporate.changeState(clientId, request.expectedRevision(), key, request.state())));
    }
}
