package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import ua.obs.access.api.v1.AccessMembership;
import ua.obs.access.api.v1.GrantMembershipRequest;
import ua.obs.access.api.v1.PermissionEffect;
import ua.obs.account.api.v1.ClientAccountPolicy;
import ua.obs.account.api.v1.PolicyDefinition;
import ua.obs.backoffice.application.change.ChangeKind;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.AccountManagement;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateManagement;
import ua.obs.backoffice.infrastructure.grpc.gateway.CustomerManagementGateway;
import ua.obs.backoffice.infrastructure.grpc.gateway.MembershipManagementGateway;
import ua.obs.backoffice.infrastructure.grpc.gateway.PaymentBackofficeGateway;
import ua.obs.corporate.api.v1.BusinessIdentifier;
import ua.obs.corporate.api.v1.ClientDetails;
import ua.obs.corporate.api.v1.ClientKind;
import ua.obs.corporate.api.v1.ClientState;
import ua.obs.corporate.api.v1.CorporateClient;
import ua.obs.corporate.api.v1.IdentifierScheme;
import ua.obs.payment.api.v1.Payment;
import ua.obs.payment.api.v1.PaymentData;
import ua.obs.payment.api.v1.PaymentState;
import ua.obs.payment.api.v1.PaymentType;
import ua.obs.userprofile.api.v1.UpdateUserRequest;
import ua.obs.userprofile.api.v1.UserProfile;

/** The typed DTOs keep the documented canonical protobuf JSON contract and accept only documented fields. */
@WebMvcTest({CompanyController.class, CompanySignatureMatrixController.class, CompanyAccountController.class, CustomerUserController.class,
        CompanyMembershipController.class, PaymentBackofficeController.class})
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class BusinessApiContractTest {
    @org.springframework.test.context.bean.override.mockito.MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;
    static final UUID COMPANY = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID PAYMENT = UUID.fromString("01991df1-1000-7000-8000-000000000007");
    static final String USER = "01900000-0000-7000-8000-000000000001";
    static final String API = "/api/backoffice/v1";
    @Autowired MockMvc mvc;
    @MockitoBean CorporateManagement corporate;
    @MockitoBean AccountManagement accounts;
    @MockitoBean ChangeRequests changes;
    @MockitoBean ua.obs.backoffice.infrastructure.grpc.gateway.SignatureMatrixGateway matrices;
    @MockitoBean CustomerManagementGateway customers;
    @MockitoBean MembershipManagementGateway memberships;
    @MockitoBean PaymentBackofficeGateway payments;
    @MockitoBean BusinessAudit audit;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    final RequestPostProcessor admin = authentication(PaymentBackofficeControllerTest.actor("ADMIN"));

    @BeforeEach void setup() {
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
    }

    @Test void responsesKeepInt64AsStringsFullEnumNamesUtcTimestampsAndOptionalPresence() throws Exception {
        when(corporate.read(COMPANY)).thenReturn(CorporateClient.newBuilder().setClientId(COMPANY.toString())
                .setState(ClientState.CLIENT_STATE_ACTIVE).setRevision(9007199254740993L)
                .setCreatedAt(Timestamp.newBuilder().setSeconds(Instant.parse("2026-10-01T00:00:00Z").getEpochSecond()).setNanos(120_000_000))
                .setDetails(ClientDetails.newBuilder().setKind(ClientKind.CLIENT_KIND_LIMITED_LIABILITY).setLegalName("Company")
                        .setIdentifier(BusinessIdentifier.newBuilder().setCountryCode("UA").setScheme(IdentifierScheme.IDENTIFIER_SCHEME_EDRPOU)))
                .build());
        mvc.perform(get(API + "/companies/{id}", COMPANY).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").isString())
                .andExpect(jsonPath("$.revision").value("9007199254740993"))
                .andExpect(jsonPath("$.state").value("CLIENT_STATE_ACTIVE"))
                .andExpect(jsonPath("$.createdAt").value("2026-10-01T00:00:00.120Z"))
                .andExpect(jsonPath("$.closedAt").doesNotExist())
                .andExpect(jsonPath("$.details.kind").value("CLIENT_KIND_LIMITED_LIABILITY"))
                .andExpect(jsonPath("$.details.identifier.scheme").value("IDENTIFIER_SCHEME_EDRPOU"))
                .andExpect(jsonPath("$.details.identifier.value").value(""))
                .andExpect(jsonPath("$.details.shortName").doesNotExist())
                .andExpect(jsonPath("$.details.resident").doesNotExist())
                .andExpect(jsonPath("$.details.legalAddress").doesNotExist())
                .andExpect(jsonPath("$.details.additionalActivities").isEmpty());

        when(payments.read(PAYMENT, null)).thenReturn(Payment.newBuilder().setId(PAYMENT.toString()).setRevision(3)
                .setState(PaymentState.PAYMENT_STATE_DRAFT)
                .setData(PaymentData.newBuilder().setType(PaymentType.PAYMENT_TYPE_DOMESTIC).setAmountMinor(0)).build());
        mvc.perform(get(API + "/payments/{id}", PAYMENT).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value("3"))
                // Explicit zero differs from an absent amount.
                .andExpect(jsonPath("$.data.amountMinor").isString())
                .andExpect(jsonPath("$.data.amountMinor").value("0"))
                .andExpect(jsonPath("$.data.currency").doesNotExist())
                .andExpect(jsonPath("$.data.swift").doesNotExist())
                .andExpect(jsonPath("$.data.taxes").isEmpty())
                .andExpect(jsonPath("$.authorizationReference").doesNotExist());
    }

    @Test void requestsRejectUndocumentedServerControlledAndMalformedFields() throws Exception {
        for (var request : java.util.List.of(
                write(post(API + "/companies"), "{\"legalName\":\"Company\",\"internalFlag\":true}"),
                write(post(API + "/companies"), "{\"legal_name\":\"Company\"}"),
                write(post(API + "/companies"), "{\"kind\":\"LIMITED_LIABILITY\"}"),
                write(post(API + "/companies"), "{\"additionalActivities\":[null]}"),
                write(put(API + "/companies/{id}/account-policy", COMPANY), "{\"expectedRevision\":0,\"definition\":{},\"actorId\":\"forged\"}"),
                write(put(API + "/companies/{id}/account-policy", COMPANY), "{\"expectedRevision\":0,\"definition\":{\"limits\":[{\"maxAmountMinor\":\"1.5\"}]}}"),
                write(patch(API + "/customer-users/{id}", USER), "{\"admin\":true}"),
                write(patch(API + "/customer-users/{id}", USER), "{\"userId\":\"01900000-0000-7000-8000-000000000002\"}"),
                write(put(API + "/customer-users/{id}/identity-status", USER), "{\"actorEmployeeId\":\"" + UUID.randomUUID() + "\"}"),
                write(put(API + "/customer-users/{id}/identity-status", USER), "{\"status\":\"BLOCKED\"}"),
                write(post(API + "/companies/{id}/memberships", COMPANY), "{\"userId\":\"" + USER + "\",\"legalEntityId\":\"" + COMPANY + "\"}")))
            mvc.perform(request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(corporate, accounts, customers, memberships);
    }

    @Test void membershipInspectionShowsScheduledVacationAndOmitsAbsentVacation() throws Exception {
        String profile = "01900000-0000-7000-8000-000000000021";
        var from = Timestamp.newBuilder().setSeconds(Instant.parse("2026-10-13T00:00:00Z").getEpochSecond()).build();
        var until = Timestamp.newBuilder().setSeconds(Instant.parse("2026-10-20T00:00:00Z").getEpochSecond()).build();
        var member = AccessMembership.newBuilder().setProfileId(profile).setUserId(USER).setLegalEntityId(COMPANY.toString())
                .setRevision(9007199254740993L).setVacation(ua.obs.access.api.v1.MemberVacation.newBuilder().setFrom(from).setUntil(until)).build();
        when(memberships.get(COMPANY.toString(), profile)).thenReturn(member);
        mvc.perform(get(API + "/companies/{clientId}/memberships/{profileId}", COMPANY, profile).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value("9007199254740993"))
                .andExpect(jsonPath("$.vacation.from").value("2026-10-13T00:00:00Z"))
                .andExpect(jsonPath("$.vacation.until").value("2026-10-20T00:00:00Z"));
        when(memberships.get(COMPANY.toString(), profile)).thenReturn(member.toBuilder().clearVacation().build());
        mvc.perform(get(API + "/companies/{clientId}/memberships/{profileId}", COMPANY, profile).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.vacation").doesNotExist());
    }

    @Test void signatureMatrixShowsItsStateAndItsResetIsOnlyRequested() throws Exception {
        when(matrices.status(COMPANY)).thenReturn(ua.obs.signature.admin.v1.MatrixStatus.newBuilder().setClientId(COMPANY.toString())
                .setRevision(4).setConfigured(true).setGroups(2).setChangePending(true).build());
        mvc.perform(get(API + "/companies/{id}/signature-matrix", COMPANY).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value("4")).andExpect(jsonPath("$.configured").value(true)).andExpect(jsonPath("$.changePending").value(true));
        String path = API + "/companies/{id}/signature-matrix/reset";
        mvc.perform(write(post(path, COMPANY), "reset-key", "{\"expectedRevision\":4,\"reason\":\"Директор звільнився\"}")).andExpect(status().isAccepted());
        verify(changes).submit(eq(ChangeKind.SIGNATURE_MATRIX_RESET), eq(COMPANY.toString()), isNull(), any(), eq("reset-key"));
        mvc.perform(write(post(path, COMPANY), "no-reason", "{\"expectedRevision\":4,\"reason\":\" \"}")).andExpect(status().isBadRequest());
        for (var role : java.util.List.of("REGULATOR", "MANAGER")) mvc.perform(post(path, COMPANY).with(authentication(PaymentBackofficeControllerTest.actor(role)))
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Idempotency-Key", "denied")
                .contentType("application/json").content("{\"expectedRevision\":4,\"reason\":\"x\"}")).andExpect(status().isForbidden());
    }

    @Test void requestsMapExactlyIntoUpstreamContracts() throws Exception {
        var submitted = ArgumentCaptor.forClass(Object.class);
        mvc.perform(write(put(API + "/companies/{id}/account-policy", COMPANY), "policy-key", """
                        {"expectedRevision":"17","definition":{
                         "limits":[{"userId":"%s","currencyCode":"UAH","maxAmountMinor":"9223372036854775807","enabled":false}]}}
                        """.formatted(USER)))
                .andExpect(status().isAccepted());
        verify(changes).submit(eq(ChangeKind.ACCOUNT_POLICY_REPLACE), eq(COMPANY.toString()), isNull(), submitted.capture(), eq("policy-key"));
        var replacement = (ua.obs.backoffice.web.request.AccountPolicyReplacementRequest) submitted.getValue();
        assertThat(replacement.expectedRevision()).isEqualTo(17);
        var definition = ua.obs.backoffice.web.mapper.AccountMapper.toProto(replacement.definition());
        when(accounts.policy(COMPANY)).thenReturn(ClientAccountPolicy.newBuilder().setClientId(COMPANY.toString()).setRevision(18).setDefinition(definition).build());
        mvc.perform(get(API + "/companies/{id}/account-policy", COMPANY).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value("18"))
                .andExpect(jsonPath("$.definition.limits[0].maxAmountMinor").isString())
                .andExpect(jsonPath("$.definition.limits[0].maxAmountMinor").value("9223372036854775807"))
                .andExpect(jsonPath("$.definition.limits[0].enabled").value(false))
                .andExpect(jsonPath("$.definition.limits[0].accountId").doesNotExist())
                .andExpect(jsonPath("$.definition.rules").doesNotExist());
        var limit = definition.getLimits(0);
        assertThat(limit.getMaxAmountMinor()).isEqualTo(Long.MAX_VALUE);
        assertThat(limit.hasEnabled()).isTrue();
        assertThat(limit.hasAccountId()).isFalse();


        var update = ArgumentCaptor.forClass(UpdateUserRequest.class);
        when(customers.update(eq(USER), update.capture(), eq("patch-key"))).thenReturn(UserProfile.getDefaultInstance());
        mvc.perform(write(patch(API + "/customer-users/{id}", USER), "patch-key",
                        "{\"expectedVersion\":\"7\",\"personal\":{\"email\":\"new@example.test\"},\"updateMask\":\"email,phoneNum\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").isString())
                .andExpect(jsonPath("$.personal").doesNotExist());
        assertThat(update.getValue().getExpectedVersion()).isEqualTo(7);
        assertThat(update.getValue().getUpdateMask().getPathsList()).containsExactly("email", "phone_num");
        assertThat(update.getValue().getPersonal().getEmail()).isEqualTo("new@example.test");
        assertThat(update.getValue().getUserId()).isEmpty();

        mvc.perform(write(post(API + "/companies/{id}/memberships", COMPANY), "grant-key", """
                        {"userId":"%s","policy":{"roles":["VIEWER"],"validFrom":"2026-01-01T02:00:00+02:00",
                         "overrides":[{"featureCode":"PAYMENTS","action":"CREATE","effect":"PERMISSION_EFFECT_DENY"}]}}
                        """.formatted(USER)))
                .andExpect(status().isAccepted());
        verify(changes).submit(eq(ChangeKind.MEMBERSHIP_GRANT), eq(COMPANY.toString()), isNull(), submitted.capture(), eq("grant-key"));
        verify(memberships, never()).grant(anyString(), any(), anyString());
        var grant = ua.obs.backoffice.web.mapper.MembershipMapper.toProto((ua.obs.backoffice.web.request.MembershipGrantRequest) submitted.getValue());
        assertThat(grant.getUserId()).isEqualTo(USER);
        assertThat(grant.getLegalEntityId()).isEmpty();
        assertThat(grant.getPolicy().getValidFrom().getSeconds()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z").getEpochSecond());
        assertThat(grant.getPolicy().getOverrides(0).getEffect()).isEqualTo(PermissionEffect.PERMISSION_EFFECT_DENY);
    }

    private MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, String body) {
        return write(request, "contract-test", body);
    }

    private MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, String key, String body) {
        return request.header("Idempotency-Key", key).with(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
