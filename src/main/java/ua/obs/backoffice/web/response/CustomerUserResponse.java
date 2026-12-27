package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import ua.obs.backoffice.web.model.PersonalData;
import ua.obs.backoffice.web.model.UserSettings;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomerUserResponse(String userId, PersonalData personal, UserSettings settings,
        String firstNameLatin, String lastNameLatin, String middleNameLatin,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long version, Instant createdAt, Instant updatedAt) {
}
