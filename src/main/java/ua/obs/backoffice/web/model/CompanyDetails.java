package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Corporate client details, accepted on create/replace and returned with a company. Mirrors the fields of
 * {@code obs.corporate.v1.ClientDetails} that Backoffice exposes; absent optional values are omitted.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CompanyDetails(String kind, String legalName, String shortName, Identifier identifier,
        BankReference bankReference, Boolean resident, String bankTypeCode, String email, String phone,
        Registration registration, Taxation taxation, Address legalAddress, Address postalAddress,
        Activity primaryActivity, List<Activity> additionalActivities) {

    public record Identifier(String countryCode, String scheme, String value) {
    }

    public record BankReference(String providerCode, String bankClientId) {
    }

    public record CivilDate(Integer year, Integer month, Integer day) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Registration(String number, CivilDate date, String place) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Taxation(String taxId, String registrationNumber, CivilDate registrationDate) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Address(String countryCode, String region, String city, String fullAddress, String postalCode,
            String street, String building) {
    }

    public record Activity(String code, String name) {
    }
}
