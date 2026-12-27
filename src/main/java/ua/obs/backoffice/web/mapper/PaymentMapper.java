package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.instant;

import ua.obs.backoffice.web.response.PaymentHistoryPageResponse;
import ua.obs.backoffice.web.response.PaymentHistoryResponse;
import ua.obs.backoffice.web.response.PaymentPageResponse;
import ua.obs.backoffice.web.response.PaymentResponse;
import ua.obs.payment.api.v1.BackofficePaymentHistoryPage;
import ua.obs.payment.api.v1.Correspondent;
import ua.obs.payment.api.v1.Party;
import ua.obs.payment.api.v1.PartyAddress;
import ua.obs.payment.api.v1.Payment;
import ua.obs.payment.api.v1.PaymentData;
import ua.obs.payment.api.v1.PaymentHistory;
import ua.obs.payment.api.v1.PaymentPage;
import ua.obs.payment.api.v1.SwiftDetails;
import ua.obs.payment.api.v1.TaxInfo;

/** Translates Payment's read-only backoffice contract into the Backoffice payment API. */
public final class PaymentMapper {
    private PaymentMapper() {
    }

    public static PaymentPageResponse toResponse(PaymentPage page) {
        return new PaymentPageResponse(page.getPaymentsList().stream().map(PaymentMapper::toResponse).toList(),
                page.getPage(), page.getSize(), page.getHasNext());
    }

    public static PaymentHistoryPageResponse toResponse(BackofficePaymentHistoryPage page) {
        return new PaymentHistoryPageResponse(page.getEventsList().stream().map(PaymentMapper::toResponse).toList(),
                page.getPage(), page.getSize(), page.getHasNext());
    }

    public static PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getClientId(), payment.getCreatedBy(),
                payment.hasData() ? toResponse(payment.getData()) : null, payment.getState().name(),
                payment.getRevision(), payment.getContentHash(),
                payment.hasAuthorizationReference() ? payment.getAuthorizationReference() : null,
                payment.hasBankPaymentId() ? payment.getBankPaymentId() : null,
                payment.hasFailureCode() ? payment.getFailureCode() : null,
                instant(payment.hasCreatedAt(), payment.getCreatedAt()),
                instant(payment.hasUpdatedAt(), payment.getUpdatedAt()));
    }

    private static PaymentHistoryResponse toResponse(PaymentHistory event) {
        return new PaymentHistoryResponse(event.getId(), event.hasFromState() ? event.getFromState().name() : null,
                event.getToState().name(), event.getRevision(), event.getOperation(), event.getCaller(),
                event.hasCode() ? event.getCode() : null, instant(event.hasOccurredAt(), event.getOccurredAt()));
    }

    private static PaymentResponse.Data toResponse(PaymentData data) {
        return new PaymentResponse.Data(data.getType().name(),
                data.hasSourceAccountId() ? data.getSourceAccountId() : null,
                data.hasDestinationAccountId() ? data.getDestinationAccountId() : null,
                data.hasDocumentNumber() ? data.getDocumentNumber() : null,
                data.hasDocumentDate() ? data.getDocumentDate() : null,
                data.hasValueDate() ? data.getValueDate() : null,
                data.hasAmountMinor() ? data.getAmountMinor() : null,
                data.hasCurrency() ? data.getCurrency() : null,
                data.hasPurpose() ? data.getPurpose() : null,
                data.hasBeneficiary() ? toResponse(data.getBeneficiary()) : null,
                data.getTaxesList().stream().map(PaymentMapper::toResponse).toList(),
                data.hasActualPayer() ? toResponse(data.getActualPayer()) : null,
                data.hasActualBeneficiary() ? toResponse(data.getActualBeneficiary()) : null,
                data.hasSwift() ? toResponse(data.getSwift()) : null);
    }

    private static PaymentResponse.Party toResponse(Party party) {
        return new PaymentResponse.Party(party.hasAccount() ? party.getAccount() : null,
                party.hasName() ? party.getName() : null, party.hasTaxId() ? party.getTaxId() : null,
                party.hasBankCode() ? party.getBankCode() : null, party.hasBankName() ? party.getBankName() : null,
                party.hasCountry() ? party.getCountry() : null, party.hasAddress() ? party.getAddress() : null,
                party.hasType() ? party.getType() : null,
                party.hasIdentificationScheme() ? party.getIdentificationScheme() : null,
                party.hasStructuredAddress() ? toResponse(party.getStructuredAddress()) : null);
    }

    private static PaymentResponse.Address toResponse(PartyAddress address) {
        return new PaymentResponse.Address(address.hasCountry() ? address.getCountry() : null,
                address.hasRegion() ? address.getRegion() : null, address.hasCity() ? address.getCity() : null,
                address.hasStreet() ? address.getStreet() : null,
                address.hasBuilding() ? address.getBuilding() : null, address.hasRoom() ? address.getRoom() : null,
                address.hasPostalCode() ? address.getPostalCode() : null);
    }

    private static PaymentResponse.TaxInfo toResponse(TaxInfo tax) {
        return new PaymentResponse.TaxInfo(tax.hasCode() ? tax.getCode() : null,
                tax.hasAdditionalInfo() ? tax.getAdditionalInfo() : null,
                tax.hasAmountMinor() ? tax.getAmountMinor() : null,
                tax.hasNotification() ? tax.getNotification() : null, tax.hasTaxType() ? tax.getTaxType() : null,
                tax.hasAccount() ? tax.getAccount() : null, tax.hasBudgetCode() ? tax.getBudgetCode() : null);
    }

    private static PaymentResponse.Swift toResponse(SwiftDetails swift) {
        return new PaymentResponse.Swift(swift.hasBeneficiaryBic() ? swift.getBeneficiaryBic() : null,
                swift.hasBeneficiaryBankAddress() ? swift.getBeneficiaryBankAddress() : null,
                swift.hasChargeBearer() ? swift.getChargeBearer() : null,
                swift.hasFeeAccountId() ? swift.getFeeAccountId() : null,
                swift.hasOperationCode() ? swift.getOperationCode() : null,
                swift.getCorrespondentsList().stream().map(PaymentMapper::toResponse).toList());
    }

    private static PaymentResponse.Correspondent toResponse(Correspondent correspondent) {
        return new PaymentResponse.Correspondent(correspondent.hasBic() ? correspondent.getBic() : null,
                correspondent.hasBankName() ? correspondent.getBankName() : null,
                correspondent.hasAccount() ? correspondent.getAccount() : null,
                correspondent.hasCountry() ? correspondent.getCountry() : null,
                correspondent.hasAddress() ? correspondent.getAddress() : null,
                correspondent.hasClearingSystemCode() ? correspondent.getClearingSystemCode() : null,
                correspondent.hasClearingBankId() ? correspondent.getClearingBankId() : null);
    }
}
