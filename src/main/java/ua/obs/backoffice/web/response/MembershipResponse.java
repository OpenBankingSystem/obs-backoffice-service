package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import ua.obs.backoffice.web.model.MembershipPolicy;
import ua.obs.backoffice.web.model.MemberVacation;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MembershipResponse(String profileId, String userId, String legalEntityId, String status,
        MembershipPolicy policy, @JsonFormat(shape = JsonFormat.Shape.STRING) long revision, Instant createdAt,
        Instant updatedAt, MemberVacation vacation) {
}
