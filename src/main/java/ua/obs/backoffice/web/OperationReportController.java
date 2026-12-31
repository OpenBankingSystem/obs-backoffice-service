package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.OperationReportGateway;
import ua.obs.backoffice.web.mapper.OperationReportMapper;
import ua.obs.backoffice.web.request.OperationReportSelection;
import ua.obs.backoffice.web.response.OperationReportResponse;

/** Totals without operations, people or amounts, so the permission to read payments is enough. */
@RestController
@RequestMapping(value = "/api/backoffice/v1/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@businessAuthorization.can(authentication, 'payments.read')")
public class OperationReportController {
    private final OperationReportGateway gateway;
    private final BusinessAudit audit;

    public OperationReportController(OperationReportGateway gateway, BusinessAudit audit) {
        this.gateway = gateway;
        this.audit = audit;
    }

    @PostMapping(value = "/operations", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OperationReportResponse> read(@Valid @RequestBody OperationReportSelection selection) {
        var report = audit.execute("OPERATION_REPORT_READ", resource(selection),
                () -> gateway.read(OperationReportMapper.request(selection)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(OperationReportMapper.response(report));
    }

    @PostMapping(value = "/operations.csv", produces = "text/csv")
    public ResponseEntity<byte[]> export(@Valid @RequestBody OperationReportSelection selection) {
        byte[] content = audit.execute("OPERATION_REPORT_EXPORT", resource(selection),
                () -> gateway.export(OperationReportMapper.request(selection)));
        String filename = selection.kind().name().toLowerCase(java.util.Locale.ROOT).replace('_', '-') + "-" + selection.from() + "-" + selection.to() + ".csv";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(content);
    }

    private static String resource(OperationReportSelection selection) {
        return selection.kind() + (selection.clientId() == null ? " clients:all" : " client:" + selection.clientId());
    }
}
