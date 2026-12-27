package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import ua.obs.backoffice.web.model.AccountPolicyDefinition;

/** Configured shared and user-specific rules; not the user's evaluated entitlements. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UserAccountPolicyResponse(String clientId, String userId,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long revision, AccountPolicyDefinition definition,
        Instant updatedAt) {
}
