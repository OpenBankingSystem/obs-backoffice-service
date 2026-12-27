package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerIdentityResponse(String userId, String status,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long securityVersion, Instant updatedAt) {
}
