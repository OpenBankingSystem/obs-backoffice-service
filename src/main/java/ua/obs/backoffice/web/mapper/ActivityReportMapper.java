package ua.obs.backoffice.web.mapper;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import ua.obs.backoffice.web.request.ActivitySelection;
import ua.obs.backoffice.web.response.ActivityReportResponse;
import ua.obs.report.api.v1.ActivityReport;
import ua.obs.report.api.v1.ActivityReportRequest;

public final class ActivityReportMapper {
    private ActivityReportMapper() {}

    public static ActivityReportRequest request(ActivitySelection selection) {
        var request = ActivityReportRequest.newBuilder()
                .setFrom(selection.from().toString()).setTo(selection.to().toString());
        if (selection.clientId() != null) request.setClientId(selection.clientId().toString());
        if (selection.userId() != null) request.setUserId(selection.userId().toString());
        if (selection instanceof ActivitySelection.Page page) {
            if (page.size() != null) request.setSize(page.size());
            if (page.pageToken() != null) request.setPageToken(page.pageToken());
        }
        return request.build();
    }

    public static ActivityReportResponse response(ActivityReport report) {
        return new ActivityReportResponse(report.hasClientId() ? report.getClientId() : null,
                report.hasUserId() ? report.getUserId() : null, report.getFrom(), report.getTo(),
                report.getEvents(), report.getActiveUsers(), report.getLogins(), report.getProfileAccesses(),
                report.hasFirstOccurredAt() ? instant(report.getFirstOccurredAt()) : null,
                report.hasLastOccurredAt() ? instant(report.getLastOccurredAt()) : null,
                report.getCountsList().stream().map(count -> new ActivityReportResponse.Count(
                        count.getAction(), count.getOutcome(), count.getEvents())).toList(),
                report.getRowsList().stream().map(row -> new ActivityReportResponse.Row(
                        instant(row.getOccurredAt()), row.getUserId(), row.hasClientId() ? row.getClientId() : null,
                        row.getAction(), row.getOutcome(), row.getChannel(), row.hasIpAddress() ? row.getIpAddress() : null,
                        row.hasDeviceId() ? row.getDeviceId() : null)).toList(),
                report.hasNextPageToken() ? report.getNextPageToken() : null);
    }

    private static Instant instant(Timestamp timestamp) {
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }
}
