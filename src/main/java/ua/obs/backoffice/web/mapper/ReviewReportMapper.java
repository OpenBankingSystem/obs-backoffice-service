package ua.obs.backoffice.web.mapper;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.util.List;
import ua.obs.backoffice.web.request.ReviewReportSelection;
import ua.obs.backoffice.web.response.ReviewReportResponse;
import ua.obs.report.api.v1.ReviewQueue;
import ua.obs.report.api.v1.ReviewReport;
import ua.obs.report.api.v1.ReviewReportRequest;

public final class ReviewReportMapper {
    private ReviewReportMapper() {}

    public static ReviewReportRequest request(ReviewReportSelection selection, List<String> queues) {
        var request = ReviewReportRequest.newBuilder().setFrom(selection.from().toString()).setTo(selection.to().toString());
        if (selection.clientId() != null) request.setClientId(selection.clientId().toString());
        for (String queue : queues) request.addQueues(ReviewQueue.valueOf("REVIEW_QUEUE_" + queue));
        return request.build();
    }

    public static ReviewReportResponse response(ReviewReport report) {
        return new ReviewReportResponse(report.hasClientId() ? report.getClientId() : null, report.getFrom(), report.getTo(),
                instant(report.getObservedTo()), report.getQueuesList().stream().map(queue -> new ReviewReportResponse.Queue(
                        queue.getQueue().name().substring("REVIEW_QUEUE_".length()), queue.getOpened(), queue.getApproved(), queue.getRefused(),
                        queue.getClosedWithoutDecision(), queue.getOpen(), queue.hasOldestOpenAt() ? instant(queue.getOldestOpenAt()) : null,
                        queue.hasMedianDecisionMillis() ? queue.getMedianDecisionMillis() : null,
                        queue.hasP95DecisionMillis() ? queue.getP95DecisionMillis() : null, queue.getTaken(),
                        queue.hasMedianTakenMillis() ? queue.getMedianTakenMillis() : null)).toList());
    }

    private static Instant instant(Timestamp value) { return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()); }
}
