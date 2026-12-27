package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import ua.obs.backoffice.web.model.CorporateRolePermission;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CorporateRoleResponse(String legalEntityId, String name, List<CorporateRolePermission> permissions,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long revision, Instant createdAt, Instant updatedAt) {
}
