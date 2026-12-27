package ua.obs.backoffice.web.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Calendar days in Europe/Kyiv. Only the JSON page accepts pagination fields. */
public sealed interface ActivitySelection {
    UUID clientId();
    UUID userId();
    LocalDate from();
    LocalDate to();

    @AssertTrue
    default boolean isValidSelection() {
        return (clientId() != null || userId() != null) && from() != null && to() != null
                && !to().isBefore(from()) && ChronoUnit.DAYS.between(from(), to()) < 366;
    }

    record Page(UUID clientId, UUID userId,
                @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate from,
                @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate to,
                @Min(1) @Max(200) Integer size,
                @Size(min = 1, max = 2048) @Pattern(regexp = "\\S+") String pageToken) implements ActivitySelection {}

    record Export(UUID clientId, UUID userId,
                  @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate from,
                  @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate to) implements ActivitySelection {}
}
