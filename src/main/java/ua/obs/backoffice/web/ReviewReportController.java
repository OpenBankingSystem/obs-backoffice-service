package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.infrastructure.grpc.gateway.ReviewReportGateway;
import ua.obs.backoffice.infrastructure.security.BusinessAuthorization;
import ua.obs.backoffice.web.mapper.ReviewReportMapper;
import ua.obs.backoffice.web.request.ReviewReportSelection;
import ua.obs.backoffice.web.response.ReviewReportResponse;

/** Each queue needs the permission of its own section; the others are left out of the report. */
@RestController
@RequestMapping(value = "/api/backoffice/v1/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@businessAuthorization.canReadReviews(authentication)")
public class ReviewReportController {
    private final ReviewReportGateway gateway;
    private final BusinessAudit audit;
    private final BusinessAuthorization authorization;

    public ReviewReportController(ReviewReportGateway gateway, BusinessAudit audit, BusinessAuthorization authorization) {
        this.gateway = gateway;
        this.audit = audit;
        this.authorization = authorization;
    }

    @PostMapping(value = "/reviews", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReviewReportResponse> read(@Valid @RequestBody ReviewReportSelection selection, Authentication authentication) {
        var queues = queues(authentication);
        var report = audit.execute("REVIEW_REPORT_READ", resource(selection, queues),
                () -> gateway.read(ReviewReportMapper.request(selection, queues)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ReviewReportMapper.response(report));
    }

    @PostMapping(value = "/reviews.csv", produces = "text/csv")
    public ResponseEntity<byte[]> export(@Valid @RequestBody ReviewReportSelection selection, Authentication authentication) {
        var queues = queues(authentication);
        byte[] content = audit.execute("REVIEW_REPORT_EXPORT", resource(selection, queues),
                () -> gateway.export(ReviewReportMapper.request(selection, queues)));
        String filename = "reviews-" + selection.from() + "-" + selection.to() + ".csv";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(content);
    }

    private List<String> queues(Authentication authentication) {
        var queues = authorization.reviewQueues(authentication);
        // A grant can be revoked between the check of the method and this one.
        if (queues.isEmpty()) throw new AccessDeniedException("No readable review queue");
        return queues;
    }

    private static String resource(ReviewReportSelection selection, List<String> queues) {
        return String.join(",", queues) + (selection.clientId() == null ? " clients:all" : " client:" + selection.clientId());
    }
}
