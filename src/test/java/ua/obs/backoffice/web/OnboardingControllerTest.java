package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ua.obs.backoffice.application.change.ChangeKind;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.OnboardingGateway;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.infrastructure.security.BusinessAuthorization;
import ua.obs.onboarding.api.v1.*;

@WebMvcTest(value = OnboardingController.class, properties = "spring.jackson.deserialization.fail-on-unknown-properties=true")
@Import(OnboardingControllerTest.MethodSecurity.class)
class OnboardingControllerTest {
    static final UUID EMPLOYEE = UUID.fromString("14ae1910-dc95-4296-93da-753daeea22df");
    static final String COMPANY = "019d0100-0000-7000-8000-000000000001";
    static final String WORKFLOW = "019d0100-0000-7000-8000-000000000003";
    static final String MIGRATION = "019d0100-0000-7000-8000-000000000004";
    static final String BEGIN = """
            {"loginIdentifier":"client.001","sourceSystem":"bank","sourceSubjectId":"source-001",
             "personal":{"firstName":"Іван","lastName":"Петренко"},
             "membershipPolicy":{"roles":["VIEWER"]}}
            """;
    static final String BATCH = """
            {"sourceSystem":"bank","legalEntityId":"019d0100-0000-7000-8000-000000000001",
             "rulesVersion":"pinned-2026-10","employees":[{"sourceSubjectId":"source-001","loginIdentifier":"client.001",
             "personal":{"firstName":"Іван"},"legacyRoles":["OLD_OWNER"],"legacyPermissions":["OLD_PAYMENTS_APPROVE"]}]}
            """;
    @Autowired MockMvc mvc;
    @MockitoBean OnboardingGateway gateway;
    @MockitoBean ChangeRequests changes;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        var workflow = Onboarding.newBuilder().setOnboardingId(WORKFLOW).setLegalEntityId(COMPANY)
                .setState(OnboardingState.ONBOARDING_STATE_COMPLETED).setActivationSecret("activation-from-owner").build();
        var batch = CompanyMigration.newBuilder().setMigrationId(MIGRATION).setLegalEntityId(COMPANY).addEmployees(workflow).build();
        when(gateway.read(anyString())).thenReturn(workflow);
        when(gateway.resume(anyString())).thenReturn(workflow);
        when(gateway.readMigration(anyString())).thenReturn(batch);
        when(gateway.deliverActivation(anyString(), anyString())).thenReturn("•••4567");
    }

    @Test void allPrivilegedReadersSeeProgressWithoutAnyActivationSecrets() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            mvc.perform(get("/api/backoffice/v1/onboarding/{id}", WORKFLOW).with(authentication(actor(role))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ONBOARDING_STATE_COMPLETED"))
                    .andExpect(jsonPath("$.activationSecret").doesNotExist());
            mvc.perform(get("/api/backoffice/v1/company-migrations/{id}", MIGRATION).with(authentication(actor(role))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.employees[0].activationSecret").doesNotExist());
        }
    }

    @Test void managerRequiresLiveReadGrantAndCanNeverResumeOrBeginEvenWithManageGrant() throws Exception {
        var manager = authentication(actor("MANAGER"));
        mvc.perform(get("/api/backoffice/v1/onboarding/{id}", WORKFLOW).with(manager)).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "onboarding.read")).thenReturn(true);
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "onboarding.manage")).thenReturn(true);
        mvc.perform(get("/api/backoffice/v1/onboarding/{id}", WORKFLOW).with(manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activationSecret").doesNotExist());
        mvc.perform(post("/api/backoffice/v1/onboarding/{id}/resume", WORKFLOW).with(manager).with(csrf()))
                .andExpect(status().isForbidden());
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "onboarding.read")).thenReturn(false);
        mvc.perform(get("/api/backoffice/v1/company-migrations/{id}", MIGRATION).with(manager)).andExpect(status().isForbidden());
        verify(gateway, never()).resume(anyString()); verify(gateway, never()).readMigration(anyString());
    }

    @Test void onlyAdministrativeRolesAskResumeAndDeliverAndNobodyReceivesActivationMaterial() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            int status = Set.of("ADMIN", "SUPER_ADMIN").contains(role) ? 200 : 403;
            int accepted = status == 200 ? 202 : 403;
            mvc.perform(post("/api/backoffice/v1/companies/{id}/onboarding", COMPANY).with(authentication(actor(role))).with(csrf())
                            .header("Idempotency-Key", "begin-key").contentType(MediaType.APPLICATION_JSON).content(BEGIN))
                    .andExpect(status().is(accepted));
            mvc.perform(post("/api/backoffice/v1/onboarding/{id}/activation-delivery", WORKFLOW).with(authentication(actor(role))).with(csrf())
                            .header("Idempotency-Key", "send-key")).andExpect(status().is(status));
            mvc.perform(post("/api/backoffice/v1/onboarding/{id}/resume", WORKFLOW).with(authentication(actor(role))).with(csrf()))
                    .andExpect(status().is(status));
            mvc.perform(post("/api/backoffice/v1/company-migrations").with(authentication(actor(role))).with(csrf())
                            .header("Idempotency-Key", "batch-key").contentType(MediaType.APPLICATION_JSON).content(BATCH))
                    .andExpect(status().is(accepted));
        }
        mvc.perform(post("/api/backoffice/v1/onboarding/{id}/resume", WORKFLOW).with(authentication(actor("ADMIN"))).with(csrf()))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("activation-from-owner"))));
        verify(changes, times(2)).submit(eq(ChangeKind.ONBOARDING_BEGIN), eq(COMPANY), isNull(), any(), eq("begin-key"));
        verify(changes, times(2)).submit(eq(ChangeKind.COMPANY_MIGRATION_BEGIN), eq(COMPANY), isNull(), any(), eq("batch-key"));
        verify(gateway, never()).begin(anyString(), any(), anyString());
        verify(gateway, never()).beginMigration(any(), anyString());
    }

    @Test void mappedSnapshotPreservesPinnedRulesPersonalDataAndLegacyRoles() throws Exception {
        mvc.perform(post("/api/backoffice/v1/company-migrations").with(authentication(actor("ADMIN"))).with(csrf())
                        .header("Idempotency-Key", "batch-key").contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isAccepted());
        var submitted = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(changes).submit(any(), any(), any(), submitted.capture(), eq("batch-key"));
        var request = ua.obs.backoffice.web.mapper.OnboardingMapper.toProto((ua.obs.backoffice.web.request.CompanyMigrationBeginRequest) submitted.getValue());
        assertThat(request.getIdempotencyKey()).isEmpty();
        assertThat(request.getRulesVersion()).isEqualTo("pinned-2026-10");
        assertThat(request.getEmployees(0).getPersonal().getFirstName()).isEqualTo("Іван");
        assertThat(request.getEmployees(0).getLegacyRolesList()).containsExactly("OLD_OWNER");
        assertThat(request.getEmployees(0).getLegacyPermissionsList()).containsExactly("OLD_PAYMENTS_APPROVE");
    }

    @Test void rejectsActorSpoofingMissingSecretsInBodyAndEmptyMigrationBeforeOwner() throws Exception {
        var admin = authentication(actor("ADMIN"));
        for (String body : List.of(BEGIN.replace("{\"loginIdentifier\"", "{\"actorEmployeeId\":\"forged\",\"loginIdentifier\""),
                BEGIN.replace("{\"loginIdentifier\"", "{\"idempotencyKey\":\"forged\",\"loginIdentifier\""),
                "{\"loginIdentifier\":\"client.001\"}")) {
            mvc.perform(post("/api/backoffice/v1/companies/{id}/onboarding", COMPANY).with(admin).with(csrf())
                            .header("Idempotency-Key", "key").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/backoffice/v1/company-migrations").with(admin).with(csrf()).header("Idempotency-Key", "key")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sourceSystem\":\"bank\",\"rulesVersion\":\"pinned\",\"employees\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gateway, changes);
    }

    static UsernamePasswordAuthenticationToken actor(String role) {
        var principal = new BackofficePrincipal(EMPLOYEE, "reader@example.test", "Reader", Set.of(role), Instant.now(), "127.0.0.1");
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
    @TestConfiguration(proxyBeanMethods = false) @EnableMethodSecurity
    @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
    static class MethodSecurity {
        @org.springframework.context.annotation.Bean
        org.springframework.security.web.SecurityFilterChain securityFilterChain(
                org.springframework.security.config.annotation.web.builders.HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated()).build();
        }
        @org.springframework.context.annotation.Bean(name = "businessAuthorization")
        BusinessAuthorization businessAuthorization(EmployeePermissionRepository grants, AuditTrail trail) {
            return new BusinessAuthorization(grants, trail, "");
        }
    }
}
