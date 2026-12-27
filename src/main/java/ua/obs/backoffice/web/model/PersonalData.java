package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Customer personal data; mirrors {@code obs.userprofile.v1.PersonalData}. Never contains credentials. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonalData(String firstName, String lastName, String middleName, String email, String phoneNum,
        String gender, String birthDate, String birthPlaceCity, String birthPlaceCountry, String countryCode,
        String region, String city, String address, String postalCode, String tin, String foreignTaxId,
        String passportType, String passportSeries, String passportNum, String passportIssuedBy,
        String passportIssuedDate, String idCardNumber, String idCardIssuedBy, String citizenshipCountry,
        String profilePhotoFileId, @JsonProperty("isUsPerson") Boolean isUsPerson) {
}
