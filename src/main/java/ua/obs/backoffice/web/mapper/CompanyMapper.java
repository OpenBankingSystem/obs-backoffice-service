package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.each;
import static ua.obs.backoffice.web.mapper.ProtoValues.enumValue;
import static ua.obs.backoffice.web.mapper.ProtoValues.instant;
import static ua.obs.backoffice.web.mapper.ProtoValues.set;

import ua.obs.backoffice.web.model.CompanyDetails;
import ua.obs.backoffice.web.response.CompanyPageResponse;
import ua.obs.backoffice.web.response.CompanyResponse;
import ua.obs.corporate.api.v1.BankClientReference;
import ua.obs.corporate.api.v1.BrowseClientsResponse;
import ua.obs.corporate.api.v1.BusinessIdentifier;
import ua.obs.corporate.api.v1.CivilDate;
import ua.obs.corporate.api.v1.ClientAddress;
import ua.obs.corporate.api.v1.ClientDetails;
import ua.obs.corporate.api.v1.ClientKind;
import ua.obs.corporate.api.v1.CorporateClient;
import ua.obs.corporate.api.v1.EconomicActivity;
import ua.obs.corporate.api.v1.IdentifierScheme;
import ua.obs.corporate.api.v1.StateRegistration;
import ua.obs.corporate.api.v1.TaxRegistration;

/** Translates between the Backoffice company API and Corporate's {@code client_registry.proto}. */
public final class CompanyMapper {
    private CompanyMapper() {
    }

    public static ClientDetails toProto(CompanyDetails details) {
        var proto = ClientDetails.newBuilder();
        set(details.kind(), kind -> proto.setKind(enumValue(ClientKind.class, kind)));
        set(details.legalName(), proto::setLegalName);
        set(details.shortName(), proto::setShortName);
        set(details.identifier(), identifier -> proto.setIdentifier(toProto(identifier)));
        set(details.bankReference(), reference -> proto.setBankReference(toProto(reference)));
        set(details.resident(), proto::setResident);
        set(details.bankTypeCode(), proto::setBankTypeCode);
        set(details.email(), proto::setEmail);
        set(details.phone(), proto::setPhone);
        set(details.registration(), registration -> proto.setRegistration(toProto(registration)));
        set(details.taxation(), taxation -> proto.setTaxation(toProto(taxation)));
        set(details.legalAddress(), address -> proto.setLegalAddress(toProto(address)));
        set(details.postalAddress(), address -> proto.setPostalAddress(toProto(address)));
        set(details.primaryActivity(), activity -> proto.setPrimaryActivity(toProto(activity)));
        each(details.additionalActivities(), activity -> proto.addAdditionalActivities(toProto(activity)));
        return proto.build();
    }

    public static CompanyResponse toResponse(CorporateClient client) {
        return new CompanyResponse(client.getClientId(), client.hasDetails() ? toModel(client.getDetails()) : null,
                client.getState().name(), client.getRevision(), instant(client.hasCreatedAt(), client.getCreatedAt()),
                instant(client.hasUpdatedAt(), client.getUpdatedAt()), instant(client.hasClosedAt(), client.getClosedAt()));
    }

    public static CompanyPageResponse toResponse(BrowseClientsResponse page) {
        return new CompanyPageResponse(page.getClientsList().stream().map(CompanyMapper::toResponse).toList(),
                page.getNextPageToken());
    }

    private static CompanyDetails toModel(ClientDetails details) {
        return new CompanyDetails(details.getKind().name(), details.getLegalName(),
                details.hasShortName() ? details.getShortName() : null,
                details.hasIdentifier() ? toModel(details.getIdentifier()) : null,
                details.hasBankReference() ? toModel(details.getBankReference()) : null,
                details.hasResident() ? details.getResident() : null,
                details.hasBankTypeCode() ? details.getBankTypeCode() : null,
                details.hasEmail() ? details.getEmail() : null,
                details.hasPhone() ? details.getPhone() : null,
                details.hasRegistration() ? toModel(details.getRegistration()) : null,
                details.hasTaxation() ? toModel(details.getTaxation()) : null,
                details.hasLegalAddress() ? toModel(details.getLegalAddress()) : null,
                details.hasPostalAddress() ? toModel(details.getPostalAddress()) : null,
                details.hasPrimaryActivity() ? toModel(details.getPrimaryActivity()) : null,
                details.getAdditionalActivitiesList().stream().map(CompanyMapper::toModel).toList());
    }

    private static BusinessIdentifier toProto(CompanyDetails.Identifier identifier) {
        var proto = BusinessIdentifier.newBuilder();
        set(identifier.countryCode(), proto::setCountryCode);
        set(identifier.scheme(), scheme -> proto.setScheme(enumValue(IdentifierScheme.class, scheme)));
        set(identifier.value(), proto::setValue);
        return proto.build();
    }

    private static CompanyDetails.Identifier toModel(BusinessIdentifier identifier) {
        return new CompanyDetails.Identifier(identifier.getCountryCode(), identifier.getScheme().name(),
                identifier.getValue());
    }

    private static BankClientReference toProto(CompanyDetails.BankReference reference) {
        var proto = BankClientReference.newBuilder();
        set(reference.providerCode(), proto::setProviderCode);
        set(reference.bankClientId(), proto::setBankClientId);
        return proto.build();
    }

    private static CompanyDetails.BankReference toModel(BankClientReference reference) {
        return new CompanyDetails.BankReference(reference.getProviderCode(), reference.getBankClientId());
    }

    private static CivilDate toProto(CompanyDetails.CivilDate date) {
        var proto = CivilDate.newBuilder();
        set(date.year(), proto::setYear);
        set(date.month(), proto::setMonth);
        set(date.day(), proto::setDay);
        return proto.build();
    }

    private static CompanyDetails.CivilDate toModel(CivilDate date) {
        return new CompanyDetails.CivilDate(date.getYear(), date.getMonth(), date.getDay());
    }

    private static StateRegistration toProto(CompanyDetails.Registration registration) {
        var proto = StateRegistration.newBuilder();
        set(registration.number(), proto::setNumber);
        set(registration.date(), date -> proto.setDate(toProto(date)));
        set(registration.place(), proto::setPlace);
        return proto.build();
    }

    private static CompanyDetails.Registration toModel(StateRegistration registration) {
        return new CompanyDetails.Registration(registration.hasNumber() ? registration.getNumber() : null,
                registration.hasDate() ? toModel(registration.getDate()) : null,
                registration.hasPlace() ? registration.getPlace() : null);
    }

    private static TaxRegistration toProto(CompanyDetails.Taxation taxation) {
        var proto = TaxRegistration.newBuilder();
        set(taxation.taxId(), proto::setTaxId);
        set(taxation.registrationNumber(), proto::setRegistrationNumber);
        set(taxation.registrationDate(), date -> proto.setRegistrationDate(toProto(date)));
        return proto.build();
    }

    private static CompanyDetails.Taxation toModel(TaxRegistration taxation) {
        return new CompanyDetails.Taxation(taxation.hasTaxId() ? taxation.getTaxId() : null,
                taxation.hasRegistrationNumber() ? taxation.getRegistrationNumber() : null,
                taxation.hasRegistrationDate() ? toModel(taxation.getRegistrationDate()) : null);
    }

    private static ClientAddress toProto(CompanyDetails.Address address) {
        var proto = ClientAddress.newBuilder();
        set(address.countryCode(), proto::setCountryCode);
        set(address.region(), proto::setRegion);
        set(address.city(), proto::setCity);
        set(address.fullAddress(), proto::setFullAddress);
        set(address.postalCode(), proto::setPostalCode);
        set(address.street(), proto::setStreet);
        set(address.building(), proto::setBuilding);
        return proto.build();
    }

    private static CompanyDetails.Address toModel(ClientAddress address) {
        return new CompanyDetails.Address(address.getCountryCode(), address.hasRegion() ? address.getRegion() : null,
                address.hasCity() ? address.getCity() : null,
                address.hasFullAddress() ? address.getFullAddress() : null,
                address.hasPostalCode() ? address.getPostalCode() : null,
                address.hasStreet() ? address.getStreet() : null,
                address.hasBuilding() ? address.getBuilding() : null);
    }

    private static EconomicActivity toProto(CompanyDetails.Activity activity) {
        var proto = EconomicActivity.newBuilder();
        set(activity.code(), proto::setCode);
        set(activity.name(), proto::setName);
        return proto.build();
    }

    private static CompanyDetails.Activity toModel(EconomicActivity activity) {
        return new CompanyDetails.Activity(activity.getCode(), activity.getName());
    }
}
