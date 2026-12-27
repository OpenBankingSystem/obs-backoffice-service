package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** List projection without identity documents or settings. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerUserSummaryResponse(String userId, String firstName, String lastName, String middleName,
        String email, String phoneNum, @JsonFormat(shape = JsonFormat.Shape.STRING) long version,
        Instant updatedAt) {
}
