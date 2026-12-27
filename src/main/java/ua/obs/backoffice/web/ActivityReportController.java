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
import ua.obs.backoffice.infrastructure.grpc.gateway.ActivityReportGateway;
import ua.obs.backoffice.web.mapper.ActivityReportMapper;
import ua.obs.backoffice.web.request.ActivitySelection;
import ua.obs.backoffice.web.response.ActivityReportResponse;

@RestController
@RequestMapping(value = "/api/backoffice/v1/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@businessAuthorization.canReadActivity(authentication, #p0.clientId(), #p0.userId())")
public class ActivityReportController {
    private final ActivityReportGateway gateway;
    private final BusinessAudit audit;

    public ActivityReportController(ActivityReportGateway gateway, BusinessAudit audit) {
        this.gateway = gateway;
        this.audit = audit;
    }

    @PostMapping(value = "/activity", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActivityReportResponse> read(@Valid @RequestBody ActivitySelection.Page selection) {
        var report = audit.execute("ACTIVITY_REPORT_READ", resource(selection),
                () -> gateway.read(ActivityReportMapper.request(selection)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ActivityReportMapper.response(report));
    }

    @PostMapping(value = "/activity.csv", produces = "text/csv")
    public ResponseEntity<byte[]> export(@Valid @RequestBody ActivitySelection.Export selection) {
        byte[] content = audit.execute("ACTIVITY_REPORT_EXPORT", resource(selection),
                () -> gateway.export(ActivityReportMapper.request(selection)));
        String filename = "activity-" + selection.from() + "-" + selection.to() + ".csv";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(content);
    }

    private static String resource(ActivitySelection selection) {
        if (selection.clientId() == null) return "user:" + selection.userId();
        return "client:" + selection.clientId() + (selection.userId() == null ? "" : " user:" + selection.userId());
    }
}
