package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import ua.obs.backoffice.web.model.CompanyDetails;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CompanyResponse(String clientId, CompanyDetails details, String state,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long revision, Instant createdAt, Instant updatedAt,
        Instant closedAt) {
}
