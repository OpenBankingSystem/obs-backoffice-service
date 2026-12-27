package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.List;

public record AuditAggregationResponse(List<Bucket> buckets, boolean truncated, String tier) {
    public record Bucket(List<String> keys, @JsonFormat(shape = JsonFormat.Shape.STRING) long events,
                         @JsonFormat(shape = JsonFormat.Shape.STRING) long distinctActors,
                         Instant firstOccurredAt, Instant lastOccurredAt) { }
}
