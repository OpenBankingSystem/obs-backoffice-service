package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** The five results add up to the created operations; failures are counted separately, by event. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OperationReportResponse(String kind, String clientId, String from, String to, long created, long executed, long rejected,
                                    long cancelled, long processing, long notSubmitted, Instant observedTo,
                                    List<Stage> stages, List<Failure> failures) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Stage(String stage, long operations, Long medianMillis, Long p95Millis) {}

    public record Failure(String action, String outcome, String reasonCode, long events, long operations) {}
}
