package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActivityReportResponse(String clientId, String userId, String from, String to,
                                     long events, long activeUsers, long logins, long profileAccesses,
                                     Instant firstOccurredAt, Instant lastOccurredAt,
                                     List<Count> counts, List<Row> rows, String nextPageToken) {
    public record Count(String action, String outcome, long events) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Row(Instant occurredAt, String userId, String clientId, String action, String outcome,
                      String channel, String ipAddress, String deviceId) {}
}
