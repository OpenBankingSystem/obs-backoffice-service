package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.change.ChangeKind;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.SignatureMatrixGateway;
import ua.obs.backoffice.web.request.SignatureMatrixResetRequest;
import ua.obs.backoffice.web.response.ChangeRequestResponse;
import ua.obs.backoffice.web.response.SignatureMatrixStatusResponse;

@RestController
@RequestMapping("/api/backoffice/v1/companies/{clientId}/signature-matrix")
public class CompanySignatureMatrixController {
    private final SignatureMatrixGateway matrices;
    private final BusinessAudit audit;
    private final ChangeRequests changes;

    public CompanySignatureMatrixController(SignatureMatrixGateway matrices, BusinessAudit audit, ChangeRequests changes) {
        this.matrices = matrices;
        this.audit = audit;
        this.changes = changes;
    }

    @GetMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.read')")
    public SignatureMatrixStatusResponse status(@PathVariable UUID clientId) {
        var status = audit.execute("COMPANY_SIGNATURE_MATRIX_READ", "signature-matrix:" + clientId, () -> matrices.status(clientId));
        return new SignatureMatrixStatusResponse(status.getClientId(), Long.toString(status.getRevision()), status.getConfigured(),
                status.getGroups(), status.getChangePending());
    }

    @PostMapping("/reset")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.manage')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ChangeRequestResponse reset(@PathVariable UUID clientId, @RequestHeader("Idempotency-Key") String key,
                                       @Valid @RequestBody SignatureMatrixResetRequest request) {
        return changes.submit(ChangeKind.SIGNATURE_MATRIX_RESET, clientId.toString(), null, request, key);
    }
}
