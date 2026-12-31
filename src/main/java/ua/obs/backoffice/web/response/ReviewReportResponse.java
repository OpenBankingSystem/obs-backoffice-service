package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Only the queues the employee may read. The four results of a queue add up to its opened requests. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReviewReportResponse(String clientId, String from, String to, Instant observedTo, List<Queue> queues) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Queue(String queue, long opened, long approved, long refused, long closedWithoutDecision, long open,
                        Instant oldestOpenAt, Long medianDecisionMillis, Long p95DecisionMillis, long taken, Long medianTakenMillis) {}
}
