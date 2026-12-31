package ua.obs.backoffice.web.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Creation dates in Europe/Kyiv: up to a year for one company, up to 31 days for the whole bank. */
public record OperationReportSelection(@NotNull Kind kind, UUID clientId,
                                     @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate from,
                                     @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDate to) {
    public enum Kind { PAYMENT, CURRENCY_EXCHANGE, DEPOSIT }

    @AssertTrue
    public boolean isValidSelection() {
        return from != null && to != null && !to.isBefore(from)
                && ChronoUnit.DAYS.between(from, to) < (clientId == null ? 31 : 366);
    }
}
