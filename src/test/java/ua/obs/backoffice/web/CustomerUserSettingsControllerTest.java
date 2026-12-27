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
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.CustomerManagementGateway;
import ua.obs.userprofile.api.v1.UpdateSettingsRequest;
import ua.obs.userprofile.api.v1.UserSettings;
import ua.obs.userprofile.api.v1.UserSettingsView;

@WebMvcTest(CustomerUserSettingsController.class)
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class CustomerUserSettingsControllerTest {
    private static final String USER = "01900000-0000-7000-8000-000000000001";
    private static final String API = "/api/backoffice/v1/customer-users/" + USER + "/settings";
    @Autowired MockMvc mvc;
    @MockitoBean CustomerManagementGateway customers;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        var view = UserSettingsView.newBuilder().setUserId(USER).setVersion(9007199254740993L)
                .setUpdatedAt(Timestamp.newBuilder().setSeconds(Instant.parse("2026-10-13T00:00:00Z").getEpochSecond()))
                .setSettings(UserSettings.newBuilder().setLanguage("uk").setTheme("DARK").setTimeZone("Europe/Kyiv")).build();
        when(customers.settings(USER)).thenReturn(view);
        when(customers.patchSettings(eq(USER), any(), anyString())).thenReturn(view);
    }

    @Test void readersReceiveOnlyPreferencesWithPreciseProfileVersionAndAdminPatchKeepsExplicitMask() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR"))
            mvc.perform(get(API).with(authentication(PaymentBackofficeControllerTest.actor(role)))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(USER)).andExpect(jsonPath("$.version").value("9007199254740993"))
                    .andExpect(jsonPath("$.settings.language").value("uk"))
                    .andExpect(jsonPath("$.updatedAt").value("2026-10-13T00:00:00Z"))
                    .andExpect(jsonPath("$.personal").doesNotExist()).andExpect(jsonPath("$.firstNameLatin").doesNotExist());
        mvc.perform(patch(API).with(authentication(PaymentBackofficeControllerTest.actor("ADMIN"))).with(csrf())
                        .header("Idempotency-Key", "preferences-1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":\"7\",\"settings\":{\"theme\":\"DARK\",\"lastCompanyId\":\"\"},\"updateMask\":\"theme,lastCompanyId\"}"))
                .andExpect(status().isOk());
        var request = ArgumentCaptor.forClass(UpdateSettingsRequest.class);
        verify(customers).patchSettings(eq(USER), request.capture(), eq("preferences-1"));
        assertThat(request.getValue().getExpectedVersion()).isEqualTo(7);
        assertThat(request.getValue().getUpdateMask().getPathsList()).containsExactly("theme", "last_company_id");
        assertThat(request.getValue().getSettings().getTheme()).isEqualTo("DARK");
        assertThat(request.getValue().getSettings().getLastCompanyId()).isEmpty();
        assertThat(request.getValue().getUserId()).isEmpty(); assertThat(request.getValue().getIdempotencyKey()).isEmpty();
    }

    @Test void readOnlyRolesAndManagerCannotPatchEvenWithUserManagementGrant() throws Exception {
        when(grants.existsByEmployeeIdAndPermissionCode(any(), eq("customers.users.manage"))).thenReturn(true);
        for (String role : List.of("SECURITY", "REGULATOR", "MANAGER"))
            mvc.perform(patch(API).with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf())
                    .header("Idempotency-Key", "preferences-1").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"expectedVersion\":1,\"settings\":{\"theme\":\"DARK\"},\"updateMask\":\"theme\"}"))
                    .andExpect(status().isForbidden());
        verifyNoInteractions(customers);
        mvc.perform(get(API).with(authentication(PaymentBackofficeControllerTest.actor("MANAGER")))).andExpect(status().isForbidden());
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, "customers.users.read")).thenReturn(true);
        mvc.perform(get(API).with(authentication(PaymentBackofficeControllerTest.actor("MANAGER")))).andExpect(status().isOk());
    }

    @Test void rejectsMissingVersionMaskSettingsKeysAndSubmittedActorOrSubject() throws Exception {
        var actor = authentication(PaymentBackofficeControllerTest.actor("ADMIN"));
        for (String body : List.of("{}", "{\"settings\":{},\"updateMask\":\"theme\"}",
                "{\"expectedVersion\":0,\"settings\":{},\"updateMask\":\"theme\"}",
                "{\"expectedVersion\":1,\"updateMask\":\"theme\"}",
                "{\"expectedVersion\":1,\"settings\":{},\"updateMask\":\"\"}",
                "{\"expectedVersion\":1,\"settings\":{},\"updateMask\":\"time_zone\"}",
                "{\"expectedVersion\":1,\"settings\":{\"admin\":true},\"updateMask\":\"theme\"}",
                "{\"expectedVersion\":1,\"settings\":{},\"updateMask\":\"theme\",\"userId\":\"" + USER + "\"}",
                "{\"expectedVersion\":1,\"settings\":{},\"updateMask\":\"theme\",\"actorEmployeeId\":\"spoof\"}"))
            mvc.perform(patch(API).with(actor).with(csrf()).header("Idempotency-Key", "preferences-1").contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isBadRequest());
        mvc.perform(patch(API).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":1,\"settings\":{\"theme\":\"DARK\"},\"updateMask\":\"theme\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(customers);
    }
}
