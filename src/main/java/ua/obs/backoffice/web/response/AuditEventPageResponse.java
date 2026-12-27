package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuditEventPageResponse(List<RecordedEvent> events, String nextPageToken, String tier) {
    public record RecordedEvent(Event event, Instant receivedAt) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Event(int schemaVersion, String eventId, Instant occurredAt, String source, String action,
                        String operation, String outcome, String reasonCode, Actor actor, String clientId,
                        Access access, Resource resource, String traceId, Map<String, String> attributes) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Actor(String type, String id, String profileId) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Access(String channel, String authMethod, String sessionId, String ipAddress,
                         String userAgent, String deviceId) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Resource(String type, String id, @JsonFormat(shape = JsonFormat.Shape.STRING) Long revision) { }
}
