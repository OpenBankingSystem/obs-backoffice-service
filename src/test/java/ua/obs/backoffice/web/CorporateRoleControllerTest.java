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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ua.obs.access.api.v1.*;
import ua.obs.backoffice.application.change.ChangeKind;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.web.mapper.CorporateRoleMapper;
import ua.obs.backoffice.web.request.CorporateRoleCreateRequest;
import ua.obs.backoffice.web.request.CorporateRoleReplacementRequest;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateRoleManagementGateway;

@WebMvcTest(CorporateRoleController.class)
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class CorporateRoleControllerTest {
    static final String COMPANY = "01900000-0000-7000-8000-000000000011";
    static final String API = "/api/backoffice/v1";
    static final String ROLES = API + "/companies/" + COMPANY + "/roles";
    @Autowired MockMvc mvc;
    @MockitoBean CorporateRoleManagementGateway gateway;
    @MockitoBean ChangeRequests changes;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        var role = AccessRole.newBuilder().setLegalEntityId(COMPANY).setName("VIEWER").setRevision(9007199254740993L)
                .setCreatedAt(Timestamp.newBuilder().setSeconds(Instant.parse("2026-10-01T00:00:00Z").getEpochSecond()))
                .addPermissions(RolePermission.newBuilder().setFeatureCode("PAYMENTS_CREATE").setAction("CREATE")).build();
        when(gateway.list(anyString(), anyInt(), anyString())).thenReturn(ListRolesResponse.newBuilder().addRoles(role).setNextPageToken("VIEWER").build());
        when(gateway.get(anyString(), anyString())).thenReturn(role);
        when(gateway.permissions()).thenReturn(ListPermissionDefinitionsResponse.newBuilder().addAllPermissions(role.getPermissionsList()).build());
        when(gateway.create(anyString(), any(), anyString())).thenReturn(role);
        when(gateway.replace(anyString(), anyString(), any(), anyString())).thenReturn(role);
    }

    @Test void privilegedReadersCanInspectCompanyRolesAndSupportedPermissionsWithExactJson() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            var actor = authentication(PaymentBackofficeControllerTest.actor(role));
            mvc.perform(get(ROLES).with(actor)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.roles[0].revision").value("9007199254740993"))
                    .andExpect(jsonPath("$.roles[0].legalEntityId").value(COMPANY))
                    .andExpect(jsonPath("$.roles[0].createdAt").value("2026-10-01T00:00:00Z"))
                    .andExpect(jsonPath("$.roles[0].updatedAt").doesNotExist())
                    .andExpect(jsonPath("$.nextPageToken").value("VIEWER"));
            mvc.perform(get(ROLES + "/VIEWER").with(actor)).andExpect(status().isOk());
            mvc.perform(get(API + "/corporate-permissions").with(actor)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.permissions[0].featureCode").value("PAYMENTS_CREATE"))
                    .andExpect(jsonPath("$.permissions[0].action").value("CREATE"));
        }
    }

    @Test void managerReadsRequireLiveGrantAndRoleChangesStayWithAdministrators() throws Exception {
        var manager = authentication(PaymentBackofficeControllerTest.actor("MANAGER"));
        mvc.perform(get(ROLES).with(manager)).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, "corporate.roles.read")).thenReturn(true);
        mvc.perform(get(ROLES).with(manager)).andExpect(status().isOk());
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, "corporate.roles.read")).thenReturn(false);
        mvc.perform(get(API + "/corporate-permissions").with(manager)).andExpect(status().isForbidden());
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, "corporate.roles.manage")).thenReturn(true);
        for (String role : List.of("MANAGER", "SECURITY", "REGULATOR")) {
            mvc.perform(write(post(ROLES), role, "{\"name\":\"TREASURER\",\"permissions\":[]}")).andExpect(status().isForbidden());
            mvc.perform(write(put(ROLES + "/VIEWER"), role, "{\"expectedRevision\":1,\"permissions\":[]}")).andExpect(status().isForbidden());
        }
        verify(gateway, never()).create(anyString(), any(), anyString());
        verify(gateway, never()).replace(anyString(), anyString(), any(), anyString());
    }

    @Test void administratorsCreateAndFullyReplacePermissionsWithoutPassingServerControlledFields() throws Exception {
        var submittedCreation = ArgumentCaptor.forClass(Object.class);
        var submittedReplacement = ArgumentCaptor.forClass(Object.class);
        for (String role : List.of("ADMIN", "SUPER_ADMIN")) {
            mvc.perform(write(post(ROLES), role, "{\"name\":\"TREASURER\",\"permissions\":[{\"featureCode\":\"PAYMENTS_CREATE\",\"action\":\"CREATE\"}]}"))
                    .andExpect(status().isAccepted());
            mvc.perform(write(put(ROLES + "/TREASURER"), role, "{\"expectedRevision\":\"9007199254740993\",\"permissions\":[]}"))
                    .andExpect(status().isAccepted());
        }
        verify(changes, times(2)).submit(eq(ChangeKind.ROLE_CREATE), eq(COMPANY), eq("TREASURER"), submittedCreation.capture(), eq("role-key"));
        verify(changes, times(2)).submit(eq(ChangeKind.ROLE_REPLACE), eq(COMPANY), eq("TREASURER"), submittedReplacement.capture(), eq("role-key"));
        verify(gateway, never()).create(anyString(), any(), anyString());
        verify(gateway, never()).replace(anyString(), anyString(), any(), anyString());
        var creation = CorporateRoleMapper.toProto((CorporateRoleCreateRequest) submittedCreation.getValue());
        var replacement = CorporateRoleMapper.toProto((CorporateRoleReplacementRequest) submittedReplacement.getValue());
        assertThat(creation.getName()).isEqualTo("TREASURER");
        assertThat(creation.getLegalEntityId()).isEmpty();
        assertThat(creation.getIdempotencyKey()).isEmpty();
        assertThat(creation.getPermissions(0).getFeatureCode()).isEqualTo("PAYMENTS_CREATE");
        assertThat(replacement.getName()).isEmpty();
        assertThat(replacement.getLegalEntityId()).isEmpty();
        assertThat(replacement.getExpectedRevision()).isEqualTo(9007199254740993L);
        assertThat(replacement.getPermissionsList()).isEmpty();
    }

    @Test void refusesUnknownAndServerControlledFieldsMissingRevisionAndMalformedPermissionPairs() throws Exception {
        for (String body : List.of(
                "{\"name\":\"TREASURER\",\"permissions\":[],\"legalEntityId\":\"" + COMPANY + "\"}",
                "{\"name\":\"TREASURER\",\"permissions\":[],\"actorEmployeeId\":\"forged\"}",
                "{\"name\":\"TREASURER\",\"permissions\":[],\"idempotencyKey\":\"forged\"}",
                "{\"name\":\"treasurer\",\"permissions\":[]}",
                "{\"name\":\"TREASURER\"}",
                "{\"name\":\"TREASURER\",\"permissions\":[null]}",
                "{\"name\":\"TREASURER\",\"permissions\":[{\"feature_code\":\"PAYMENTS_CREATE\",\"action\":\"CREATE\"}]}",
                "{\"name\":\"TREASURER\",\"permissions\":[{\"featureCode\":\"*\",\"action\":\"CREATE\"}]}",
                "{\"name\":\"TREASURER\",\"permissions\":[{\"featureCode\":\"PAYMENTS_CREATE\",\"action\":\"CREATE\",\"effect\":\"DENY\"}]}"))
            mvc.perform(write(post(ROLES), "ADMIN", body)).andExpect(status().isBadRequest());
        for (String body : List.of("{\"permissions\":[]}", "{\"expectedRevision\":0,\"permissions\":[]}",
                "{\"expectedRevision\":1,\"permissions\":[],\"name\":\"OWNER\"}",
                "{\"expectedRevision\":1}", "{\"expectedRevision\":\"1.5\",\"permissions\":[]}"))
            mvc.perform(write(put(ROLES + "/VIEWER"), "ADMIN", body)).andExpect(status().isBadRequest());
        mvc.perform(post(ROLES).with(authentication(PaymentBackofficeControllerTest.actor("ADMIN"))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"TREASURER\",\"permissions\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gateway, changes);
    }

    private static MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, String role, String body) {
        return request.with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf())
                .header("Idempotency-Key", "role-key").contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
