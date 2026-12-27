package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Selection only; the authenticated employee is always supplied by Backoffice. */
public record AuditFilterRequest(@NotNull Instant occurredFrom, @NotNull Instant occurredTo, UUID clientId,
                                 ActorType actorType, @Size(max = 200) String actorId,
                                 @Size(max = 50) List<@NotNull Operation> operations,
                                 @Size(max = 50) List<@NotNull String> actions,
                                 @Size(max = 50) List<@NotNull String> sources,
                                 @Size(max = 50) List<@NotNull Outcome> outcomes,
                                 @Size(max = 50) List<@NotNull Channel> channels,
                                 @Size(max = 64) String resourceType, @Size(max = 128) String resourceId,
                                 @Size(max = 64) String sessionId, @Size(max = 45) String ipAddress) {
    public enum ActorType {
        AUDIT_ACTOR_TYPE_CUSTOMER_USER, AUDIT_ACTOR_TYPE_EMPLOYEE, AUDIT_ACTOR_TYPE_WORKLOAD,
        AUDIT_ACTOR_TYPE_SYSTEM, AUDIT_ACTOR_TYPE_ANONYMOUS
    }
    public enum Operation {
        AUDIT_OPERATION_CREATE, AUDIT_OPERATION_UPDATE, AUDIT_OPERATION_DELETE, AUDIT_OPERATION_LOGIN,
        AUDIT_OPERATION_LOGOUT, AUDIT_OPERATION_SIGN, AUDIT_OPERATION_SUBMIT, AUDIT_OPERATION_CANCEL
    }
    public enum Outcome { AUDIT_OUTCOME_SUCCESS, AUDIT_OUTCOME_DENIED, AUDIT_OUTCOME_FAILED }
    public enum Channel { AUDIT_CHANNEL_WEB, AUDIT_CHANNEL_MOBILE, AUDIT_CHANNEL_API, AUDIT_CHANNEL_BACKOFFICE, AUDIT_CHANNEL_SYSTEM }
}
