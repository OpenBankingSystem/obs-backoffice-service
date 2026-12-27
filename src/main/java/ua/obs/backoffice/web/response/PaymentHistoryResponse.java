package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentHistoryResponse(String id, String fromState, String toState,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long revision, String operation, String caller, String code,
        Instant occurredAt) {
}
