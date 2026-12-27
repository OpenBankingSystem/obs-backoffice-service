package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Explicit safe card views; PAN, CVV, bank callbacks and vault resolution are outside the employee API. */
public final class CardModels {
    private CardModels() { }
    public enum Form { PHYSICAL, VIRTUAL }
    public enum Action { ACTIVATE, SUSPEND, RESUME, CLOSE, REPLACE, UPDATE_CONTROLS, UPDATE_LIMITS,
        PROVISION_WALLET, SUSPEND_WALLET, RESUME_WALLET, REMOVE_WALLET }
    public record Issue(@NotNull UUID holderId, @NotNull UUID accountId,
            @NotNull @Pattern(regexp="[A-Z0-9_-]{1,32}") String providerCode,
            @NotNull @Pattern(regexp="[A-Za-z0-9_.-]{1,64}") String productCode,
            @NotNull Form form, @NotNull @Pattern(regexp="[A-Z][A-Z .'-]{0,25}") String holderName) { }
    public record Controls(@NotNull Boolean onlinePayments, @NotNull Boolean mailPhoneOrders,
            @NotNull Boolean verificationRequired) { }
    public record Limit(@NotNull @Pattern(regexp="TOTAL|CASH_ATM|POS|ONLINE|OTHER") String category,
            @NotNull @Pattern(regexp="INSTANT|DAY|WEEK|MONTH|QUARTER|YEAR") String period,
            @NotNull @Pattern(regexp="[A-Z]{3}") String currency,
            @NotNull @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) Long amountMinor,
            @PositiveOrZero Integer transactionCount) { }
    public record Wallet(@NotNull @Pattern(regexp="[A-Z0-9_-]{1,32}") String walletProvider,
            @NotNull @Pattern(regexp="[A-Za-z0-9_.:-]{1,128}") String deviceReference) { }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Change(@NotNull @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) Long expectedRevision,
            @NotNull Action action, @Size(max=128) String reason, @Valid Controls controls,
            @Size(max=32) List<@NotNull @Valid Limit> limits, @Valid Wallet wallet) { }
    public record WalletToken(Wallet enrollment, String reference, String state) { }
    public record Card(UUID id, UUID holderId, UUID accountId, String providerCode, String productCode, String form,
            String holderName, String maskedPan, YearMonth expiry, UUID storedCardToken, String state,
            Controls controls, List<Limit> limits, List<WalletToken> wallets, UUID pendingCommand,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long revision, Instant createdAt, Instant updatedAt) { }
    public record Command(UUID id, UUID cardId, String action, String status, String bankRequestId,
            String rejectionCode, int attempts, Instant createdAt, Instant updatedAt) { }
    public record Accepted(Card card, Command command) { }
    public record Page(List<Card> cards, String nextPageToken) { }
}
