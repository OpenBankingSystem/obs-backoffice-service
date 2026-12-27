package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.enumValue;
import static ua.obs.backoffice.web.mapper.ProtoValues.instant;
import static ua.obs.backoffice.web.mapper.ProtoValues.set;

import com.google.protobuf.util.FieldMaskUtil;
import ua.obs.auth.api.v1.CustomerIdentity;
import ua.obs.auth.api.v1.IdentityStatus;
import ua.obs.auth.api.v1.ProvisionCustomerIdentityRequest;
import ua.obs.auth.api.v1.ProvisionCustomerIdentityResponse;
import ua.obs.auth.api.v1.SetIdentityStatusRequest;
import ua.obs.backoffice.web.model.PersonalData;
import ua.obs.backoffice.web.model.UserSettings;
import ua.obs.backoffice.web.request.CustomerIdentityProvisionRequest;
import ua.obs.backoffice.web.request.CustomerUserCreateRequest;
import ua.obs.backoffice.web.request.CustomerUserUpdateRequest;
import ua.obs.backoffice.web.request.CustomerUserSettingsRequest;
import ua.obs.backoffice.web.request.IdentityStatusChangeRequest;
import ua.obs.backoffice.web.response.CustomerIdentityProvisionResponse;
import ua.obs.backoffice.web.response.CustomerIdentityResponse;
import ua.obs.backoffice.web.response.CustomerUserPageResponse;
import ua.obs.backoffice.web.response.CustomerUserResponse;
import ua.obs.backoffice.web.response.CustomerUserSummaryResponse;
import ua.obs.backoffice.web.response.CustomerUserSettingsResponse;
import ua.obs.userprofile.api.v1.CreateUserRequest;
import ua.obs.userprofile.api.v1.ListUsersResponse;
import ua.obs.userprofile.api.v1.UpdateUserRequest;
import ua.obs.userprofile.api.v1.UpdateSettingsRequest;
import ua.obs.userprofile.api.v1.UserSettingsView;
import ua.obs.userprofile.api.v1.UserProfile;
import ua.obs.userprofile.api.v1.UserSummary;

/**
 * Translates between the Backoffice customer API and User Profile/customer Auth contracts. Idempotency keys,
 * path identifiers and the acting employee are never mapped from a request body.
 */
public final class CustomerUserMapper {
    private CustomerUserMapper() {
    }

    public static ProvisionCustomerIdentityRequest toProto(CustomerIdentityProvisionRequest request) {
        var proto = ProvisionCustomerIdentityRequest.newBuilder();
        set(request.sourceSystem(), proto::setSourceSystem);
        set(request.sourceSubjectId(), proto::setSourceSubjectId);
        return proto.build();
    }

    public static CreateUserRequest toProto(CustomerUserCreateRequest request) {
        var proto = CreateUserRequest.newBuilder();
        set(request.userId(), proto::setUserId);
        set(request.personal(), personal -> proto.setPersonal(toProto(personal)));
        set(request.settings(), settings -> proto.setSettings(toProto(settings)));
        return proto.build();
    }

    public static UpdateUserRequest toProto(CustomerUserUpdateRequest request) {
        var proto = UpdateUserRequest.newBuilder();
        set(request.expectedVersion(), proto::setExpectedVersion);
        set(request.personal(), personal -> proto.setPersonal(toProto(personal)));
        // Same conversion as canonical protobuf JSON: "email,phoneNum" becomes paths email and phone_num.
        set(request.updateMask(), mask -> proto.setUpdateMask(FieldMaskUtil.fromJsonString(mask)));
        return proto.build();
    }

    public static SetIdentityStatusRequest toProto(IdentityStatusChangeRequest request) {
        var proto = SetIdentityStatusRequest.newBuilder();
        set(request.expectedSecurityVersion(), proto::setExpectedSecurityVersion);
        set(request.status(), status -> proto.setStatus(enumValue(IdentityStatus.class, status)));
        return proto.build();
    }

    public static UpdateSettingsRequest toProto(CustomerUserSettingsRequest request) {
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 1 || request.settings() == null
                || request.updateMask() == null || !request.updateMask().matches("[a-z][A-Za-z]*(?:,[a-z][A-Za-z]*){0,5}"))
            throw ProtoValues.invalid();
        return UpdateSettingsRequest.newBuilder().setExpectedVersion(request.expectedVersion()).setSettings(toProto(request.settings()))
                .setUpdateMask(FieldMaskUtil.fromJsonString(request.updateMask())).build();
    }

    public static CustomerUserPageResponse toResponse(ListUsersResponse page) {
        return new CustomerUserPageResponse(page.getUsersList().stream().map(CustomerUserMapper::toResponse).toList(),
                page.getNextPageToken());
    }

    public static CustomerUserResponse toResponse(UserProfile profile) {
        return new CustomerUserResponse(profile.getUserId(),
                profile.hasPersonal() ? toModel(profile.getPersonal()) : null,
                profile.hasSettings() ? toModel(profile.getSettings()) : null,
                profile.getFirstNameLatin(), profile.getLastNameLatin(), profile.getMiddleNameLatin(),
                profile.getVersion(), instant(profile.hasCreatedAt(), profile.getCreatedAt()),
                instant(profile.hasUpdatedAt(), profile.getUpdatedAt()));
    }

    public static CustomerIdentityProvisionResponse toResponse(ProvisionCustomerIdentityResponse identity) {
        return new CustomerIdentityProvisionResponse(identity.getUserId(), identity.getStatus().name());
    }

    public static CustomerIdentityResponse toResponse(CustomerIdentity identity) {
        return new CustomerIdentityResponse(identity.getUserId(), identity.getStatus().name(),
                identity.getSecurityVersion(), instant(identity.hasUpdatedAt(), identity.getUpdatedAt()));
    }

    public static CustomerUserSettingsResponse toResponse(UserSettingsView view) {
        return new CustomerUserSettingsResponse(view.getUserId(), view.hasSettings() ? toModel(view.getSettings()) : null,
                view.getVersion(), instant(view.hasUpdatedAt(), view.getUpdatedAt()));
    }

    private static CustomerUserSummaryResponse toResponse(UserSummary user) {
        return new CustomerUserSummaryResponse(user.getUserId(), user.getFirstName(), user.getLastName(),
                user.getMiddleName(), user.getEmail(), user.getPhoneNum(), user.getVersion(),
                instant(user.hasUpdatedAt(), user.getUpdatedAt()));
    }

    static ua.obs.userprofile.api.v1.PersonalData toProto(PersonalData personal) {
        var proto = ua.obs.userprofile.api.v1.PersonalData.newBuilder();
        set(personal.firstName(), proto::setFirstName);
        set(personal.lastName(), proto::setLastName);
        set(personal.middleName(), proto::setMiddleName);
        set(personal.email(), proto::setEmail);
        set(personal.phoneNum(), proto::setPhoneNum);
        set(personal.gender(), proto::setGender);
        set(personal.birthDate(), proto::setBirthDate);
        set(personal.birthPlaceCity(), proto::setBirthPlaceCity);
        set(personal.birthPlaceCountry(), proto::setBirthPlaceCountry);
        set(personal.countryCode(), proto::setCountryCode);
        set(personal.region(), proto::setRegion);
        set(personal.city(), proto::setCity);
        set(personal.address(), proto::setAddress);
        set(personal.postalCode(), proto::setPostalCode);
        set(personal.tin(), proto::setTin);
        set(personal.foreignTaxId(), proto::setForeignTaxId);
        set(personal.passportType(), proto::setPassportType);
        set(personal.passportSeries(), proto::setPassportSeries);
        set(personal.passportNum(), proto::setPassportNum);
        set(personal.passportIssuedBy(), proto::setPassportIssuedBy);
        set(personal.passportIssuedDate(), proto::setPassportIssuedDate);
        set(personal.idCardNumber(), proto::setIdCardNumber);
        set(personal.idCardIssuedBy(), proto::setIdCardIssuedBy);
        set(personal.citizenshipCountry(), proto::setCitizenshipCountry);
        set(personal.profilePhotoFileId(), proto::setProfilePhotoFileId);
        set(personal.isUsPerson(), proto::setIsUsPerson);
        return proto.build();
    }

    private static PersonalData toModel(ua.obs.userprofile.api.v1.PersonalData personal) {
        return new PersonalData(personal.getFirstName(), personal.getLastName(), personal.getMiddleName(),
                personal.getEmail(), personal.getPhoneNum(), personal.getGender(), personal.getBirthDate(),
                personal.getBirthPlaceCity(), personal.getBirthPlaceCountry(), personal.getCountryCode(),
                personal.getRegion(), personal.getCity(), personal.getAddress(), personal.getPostalCode(),
                personal.getTin(), personal.getForeignTaxId(), personal.getPassportType(),
                personal.getPassportSeries(), personal.getPassportNum(), personal.getPassportIssuedBy(),
                personal.getPassportIssuedDate(), personal.getIdCardNumber(), personal.getIdCardIssuedBy(),
                personal.getCitizenshipCountry(), personal.getProfilePhotoFileId(), personal.getIsUsPerson());
    }

    static ua.obs.userprofile.api.v1.UserSettings toProto(UserSettings settings) {
        var proto = ua.obs.userprofile.api.v1.UserSettings.newBuilder();
        set(settings.language(), proto::setLanguage);
        set(settings.theme(), proto::setTheme);
        set(settings.timeZone(), proto::setTimeZone);
        set(settings.tableSettingsJson(), proto::setTableSettingsJson);
        set(settings.lastCompanyId(), proto::setLastCompanyId);
        set(settings.preferredCurrency(), proto::setPreferredCurrency);
        return proto.build();
    }

    private static UserSettings toModel(ua.obs.userprofile.api.v1.UserSettings settings) {
        return new UserSettings(settings.getLanguage(), settings.getTheme(), settings.getTimeZone(),
                settings.getTableSettingsJson(), settings.getLastCompanyId(), settings.getPreferredCurrency());
    }
}
