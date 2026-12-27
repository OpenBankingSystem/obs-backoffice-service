package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** Bank-owned account snapshot; amounts are signed minor units serialized as decimal strings. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountResponse(String id, Details data, @JsonFormat(shape = JsonFormat.Shape.STRING) long revision,
        Instant createdAt, Instant updatedAt) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Details(String clientId, String providerCode, String bankAccountId, String companyName,
            String accountName, String bankClientId, String accountNumber, String balanceAccountCode,
            String currencyCode, Integer currencyNumericCode, String status, String accountTypeName,
            String bankAccountType, String branchName,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long balance,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long blockedAmount,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long overdraftLimit,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long balanceBeginDay,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long turnoverDebit,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long turnoverCredit,
            Instant openedDate, Instant dateLastMove, Instant dateFirstMove, Instant lastSyncedAt,
            Boolean mainAccount, Instant closedDate) {
    }
}
