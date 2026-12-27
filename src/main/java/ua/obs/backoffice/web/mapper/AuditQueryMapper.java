package ua.obs.backoffice.web.mapper;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;
import ua.obs.audit.api.v1.*;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.web.request.AuditFilterRequest;
import ua.obs.backoffice.web.request.AuditAggregationRequest;
import ua.obs.backoffice.web.response.AuditEventPageResponse;
import ua.obs.backoffice.web.response.AuditAggregationResponse;

/** Explicit JSON contract keeps protobuf internals and default optional fields out of employee responses. */
public final class AuditQueryMapper {
    private AuditQueryMapper() { }

    public static AuditFilter filter(AuditFilterRequest request) {
        if (request == null || request.occurredFrom() == null || request.occurredTo() == null)
            throw new BackofficeProblem(400, "INVALID_AUDIT_QUERY");
        var filter = AuditFilter.newBuilder().setOccurredFrom(timestamp(request.occurredFrom())).setOccurredTo(timestamp(request.occurredTo()));
        if (request.clientId() != null) filter.setClientId(request.clientId().toString());
        if (request.actorType() != null) filter.setActorType(AuditActorType.valueOf(request.actorType().name()));
        if (request.actorId() != null) filter.setActorId(request.actorId());
        filter.addAllOperations(map(request.operations(), value -> AuditOperation.valueOf(value.name())))
                .addAllActions(empty(request.actions())).addAllSources(empty(request.sources()))
                .addAllOutcomes(map(request.outcomes(), value -> AuditOutcome.valueOf(value.name())))
                .addAllChannels(map(request.channels(), value -> AuditChannel.valueOf(value.name())));
        if (request.resourceType() != null) filter.setResourceType(request.resourceType());
        if (request.resourceId() != null) filter.setResourceId(request.resourceId());
        if (request.sessionId() != null) filter.setSessionId(request.sessionId());
        if (request.ipAddress() != null) filter.setIpAddress(request.ipAddress());
        return filter.build();
    }

    public static List<AuditGroupBy> groups(List<AuditAggregationRequest.GroupBy> groups) {
        return map(groups, value -> AuditGroupBy.valueOf(value.name()));
    }

    public static AuditEventPageResponse response(AuditEventPage page) {
        return new AuditEventPageResponse(page.getEventsList().stream().map(record ->
                new AuditEventPageResponse.RecordedEvent(event(record.getEvent()), instant(record.hasReceivedAt(), record.getReceivedAt()))).toList(),
                page.hasNextPageToken() ? page.getNextPageToken() : null, page.getTier().name());
    }

    public static AuditAggregationResponse response(AuditAggregation result) {
        return new AuditAggregationResponse(result.getBucketsList().stream().map(bucket ->
                new AuditAggregationResponse.Bucket(bucket.getKeysList(), bucket.getEvents(), bucket.getDistinctActors(),
                        instant(bucket.hasFirstOccurredAt(), bucket.getFirstOccurredAt()),
                        instant(bucket.hasLastOccurredAt(), bucket.getLastOccurredAt()))).toList(), result.getTruncated(), result.getTier().name());
    }

    private static AuditEventPageResponse.Event event(AuditEvent value) {
        var actor = value.getActor();
        var access = value.getAccess();
        var resource = value.getResource();
        return new AuditEventPageResponse.Event(value.getSchemaVersion(), value.getEventId(), instant(value.hasOccurredAt(), value.getOccurredAt()),
                value.getSource(), value.getAction(), value.getOperation().name(), value.getOutcome().name(),
                value.hasReasonCode() ? value.getReasonCode() : null,
                value.hasActor() ? new AuditEventPageResponse.Actor(actor.getType().name(), actor.getId(), actor.hasProfileId() ? actor.getProfileId() : null) : null,
                value.hasClientId() ? value.getClientId() : null,
                value.hasAccess() ? new AuditEventPageResponse.Access(access.getChannel().name(), access.hasAuthMethod() ? access.getAuthMethod() : null,
                        access.hasSessionId() ? access.getSessionId() : null, access.hasIpAddress() ? access.getIpAddress() : null,
                        access.hasUserAgent() ? access.getUserAgent() : null, access.hasDeviceId() ? access.getDeviceId() : null) : null,
                value.hasResource() ? new AuditEventPageResponse.Resource(resource.getType(), resource.getId(), resource.hasRevision() ? resource.getRevision() : null) : null,
                value.hasTraceId() ? value.getTraceId() : null, value.getAttributesMap());
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.newBuilder().setSeconds(value.getEpochSecond()).setNanos(value.getNano()).build();
    }
    private static Instant instant(boolean present, Timestamp value) {
        return present ? Instant.ofEpochSecond(value.getSeconds(), value.getNanos()) : null;
    }
    private static <T> List<T> empty(List<T> values) { return values == null ? List.of() : values; }
    private static <T, R> List<R> map(List<T> values, Function<T, R> mapper) {
        if (values != null && values.stream().anyMatch(value -> value == null)) throw new BackofficeProblem(400, "INVALID_AUDIT_QUERY");
        return empty(values).stream().map(mapper).toList();
    }
}
