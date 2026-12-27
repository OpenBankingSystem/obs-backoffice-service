package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import ua.obs.backoffice.web.model.AccountPolicyDefinition;

/** Revision 0 means the company has no policy yet. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountPolicyResponse(String clientId, @JsonFormat(shape = JsonFormat.Shape.STRING) long revision,
        AccountPolicyDefinition definition, Instant updatedAt) {
}
