package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Read-only payment view. Amounts are integer minor units as decimal strings; explicit zero differs from absent. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentResponse(String id, String clientId, String createdBy, Data data, String state,
        @JsonFormat(shape = JsonFormat.Shape.STRING) long revision, String contentHash,
        String authorizationReference, String bankPaymentId, String failureCode, Instant createdAt,
        Instant updatedAt) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Data(String type, String sourceAccountId, String destinationAccountId, String documentNumber,
            String documentDate, String valueDate, @JsonFormat(shape = JsonFormat.Shape.STRING) Long amountMinor,
            String currency, String purpose, Party beneficiary, List<TaxInfo> taxes, Party actualPayer,
            Party actualBeneficiary, Swift swift) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Party(String account, String name, String taxId, String bankCode, String bankName, String country,
            String address, String type, String identificationScheme, Address structuredAddress) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Address(String country, String region, String city, String street, String building, String room,
            String postalCode) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TaxInfo(String code, String additionalInfo,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Long amountMinor, String notification, String taxType,
            String account, String budgetCode) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Swift(String beneficiaryBic, String beneficiaryBankAddress, String chargeBearer,
            String feeAccountId, String operationCode, List<Correspondent> correspondents) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Correspondent(String bic, String bankName, String account, String country, String address,
            String clearingSystemCode, String clearingBankId) {
    }
}
