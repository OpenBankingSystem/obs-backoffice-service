package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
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
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.http.CardManagementGateway;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.infrastructure.security.BusinessAuthorization;
import ua.obs.backoffice.web.model.CardModels.*;

@WebMvcTest(value = CompanyCardController.class, properties = "spring.jackson.deserialization.fail-on-unknown-properties=true")
@Import(CompanyCardControllerTest.MethodSecurity.class)
class CompanyCardControllerTest {
    static final UUID EMPLOYEE = UUID.fromString("14ae1910-dc95-4296-93da-753daeea22df");
    static final UUID CLIENT = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID CARD = UUID.fromString("019d0100-0000-7000-8000-000000000002");
    static final UUID HOLDER = UUID.fromString("019d0100-0000-7000-8000-000000000003");
    static final UUID ACCOUNT = UUID.fromString("019d0100-0000-7000-8000-000000000004");
    static final UUID COMMAND = UUID.fromString("019d0100-0000-7000-8000-000000000005");
    static final String BASE = "/api/backoffice/v1/companies/" + CLIENT + "/cards";
    static final String ISSUE = """
            {"holderId":"019d0100-0000-7000-8000-000000000003","accountId":"019d0100-0000-7000-8000-000000000004",
             "providerCode":"BANK","productCode":"CORPORATE-VISA","form":"PHYSICAL","holderName":"IVAN PETRENKO"}
            """;
    static final String CHANGE = "{\"expectedRevision\":\"9007199254740995\",\"action\":\"SUSPEND\",\"reason\":\"approved\"}";
    @Autowired MockMvc mvc;
    @MockitoBean CardManagementGateway gateway;
    @MockitoBean BusinessAudit audit;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        when(audit.execute(anyString(), anyString(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        var card = new Card(CARD, HOLDER, ACCOUNT, "BANK", "CORPORATE-VISA", "PHYSICAL", "IVAN PETRENKO",
                "411111******1111", YearMonth.of(2030, 1), null, "ACTIVE", new Controls(false, false, true),
                List.of(new Limit("TOTAL", "MONTH", "UAH", 9007199254740993L, null)), List.of(), null,
                9007199254740995L, Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-01T00:00:00Z"));
        var command = new Command(COMMAND, CARD, "SUSPEND", "PENDING", null, null, 0, Instant.now(), Instant.now());
        when(gateway.list(any(), any(), anyInt(), anyString())).thenReturn(new Page(List.of(card), "cursor"));
        when(gateway.read(any(), any())).thenReturn(card);
        when(gateway.command(any(), any(), any())).thenReturn(command);
        when(gateway.issue(any(), anyString(), any())).thenReturn(new Accepted(card, command));
        when(gateway.change(any(), any(), anyString(), any())).thenReturn(new Accepted(card, command));
    }

    @Test void privilegedRolesCanReadCardsAndProgressWithLosslessAmountsAndRevisions() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            mvc.perform(get(BASE).with(authentication(actor(role))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.cards[0].revision").value("9007199254740995"))
                    .andExpect(jsonPath("$.cards[0].limits[0].amountMinor").value("9007199254740993"));
            mvc.perform(get(BASE + "/{id}", CARD).with(authentication(actor(role))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.maskedPan").value("411111******1111"))
                    .andExpect(jsonPath("$.pan").doesNotExist()).andExpect(jsonPath("$.cvv").doesNotExist());
            mvc.perform(get(BASE + "/{card}/commands/{command}", CARD, COMMAND).with(authentication(actor(role))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        }
        verify(audit, times(4)).execute(eq("CARDS_LIST"), eq("client:" + CLIENT), any());
    }

    @Test void managerNeedsSpecificLiveReadGrantAndCannotWriteEvenWithManageGrant() throws Exception {
        var manager = authentication(actor("MANAGER"));
        mvc.perform(get(BASE).with(manager)).andExpect(status().isForbidden()); verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "cards.read")).thenReturn(true);
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "cards.manage")).thenReturn(true);
        mvc.perform(get(BASE).with(manager)).andExpect(status().isOk());
        mvc.perform(post(BASE + "/issue").with(manager).with(csrf()).header("Idempotency-Key", "key")
                        .contentType(MediaType.APPLICATION_JSON).content(ISSUE)).andExpect(status().isForbidden());
        when(grants.existsByEmployeeIdAndPermissionCode(EMPLOYEE, "cards.read")).thenReturn(false);
        mvc.perform(get(BASE + "/{id}", CARD).with(manager)).andExpect(status().isForbidden());
        verify(gateway, never()).issue(any(), anyString(), any()); verify(gateway, never()).read(any(), any());
    }

    @Test void onlyAdministrativeRolesCanIssueAndSubmitCommandsAndOwnerPathsComeFromUri() throws Exception {
        for (String role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            int expected = Set.of("ADMIN", "SUPER_ADMIN").contains(role) ? 202 : 403;
            mvc.perform(post(BASE + "/issue").with(authentication(actor(role))).with(csrf()).header("Idempotency-Key", "issue-key")
                            .contentType(MediaType.APPLICATION_JSON).content(ISSUE)).andExpect(status().is(expected));
            mvc.perform(post(BASE + "/{id}/commands", CARD).with(authentication(actor(role))).with(csrf()).header("Idempotency-Key", "change-key")
                            .contentType(MediaType.APPLICATION_JSON).content(CHANGE)).andExpect(status().is(expected));
        }
        var issue = org.mockito.ArgumentCaptor.forClass(Issue.class);
        var change = org.mockito.ArgumentCaptor.forClass(Change.class);
        verify(gateway, times(2)).issue(eq(CLIENT), eq("issue-key"), issue.capture());
        verify(gateway, times(2)).change(eq(CLIENT), eq(CARD), eq("change-key"), change.capture());
        assertThat(issue.getValue().holderId()).isEqualTo(HOLDER); assertThat(issue.getValue().accountId()).isEqualTo(ACCOUNT);
        assertThat(change.getValue().expectedRevision()).isEqualTo(9007199254740995L);
        verify(audit, times(2)).execute(eq("CARD_ISSUE"), eq("client:" + CLIENT), any());
        verify(audit, times(2)).execute(eq("CARD_CHANGE"), eq("card:" + CARD), any());
    }

    @Test void rejectsSpoofedActorsCompanyIdsAndSensitiveBankPayloadsInRequestBody() throws Exception {
        var admin = authentication(actor("ADMIN"));
        for (String field : List.of("actorEmployeeId", "employeeId", "clientId", "pan", "cvv", "bankResult")) {
            String forged = ISSUE.replace("{\"holderId\"", "{\"" + field + "\":\"forged\",\"holderId\"");
            mvc.perform(post(BASE + "/issue").with(admin).with(csrf()).header("Idempotency-Key", "key")
                            .contentType(MediaType.APPLICATION_JSON).content(forged)).andExpect(status().isBadRequest());
        }
        mvc.perform(post(BASE + "/{id}/commands", CARD).with(admin).with(csrf()).header("Idempotency-Key", "key")
                        .contentType(MediaType.APPLICATION_JSON).content(CHANGE.replace("{", "{\"cardId\":\"forged\",")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
    }

    @Test void validatesNestedLimitsPagingEnumsAndRequiredRevisionBeforeUpstream() throws Exception {
        var admin = authentication(actor("ADMIN"));
        for (String query : List.of("pageSize=0", "pageSize=101", "holderId=not-a-uuid", "pageToken=" + "x".repeat(4097)))
            mvc.perform(get(BASE + "?" + query).with(admin)).andExpect(status().isBadRequest());
        for (String change : List.of("{\"action\":\"SUSPEND\"}", "{\"expectedRevision\":-1,\"action\":\"SUSPEND\"}",
                "{\"expectedRevision\":1,\"action\":\"ISSUE\"}",
                "{\"expectedRevision\":1,\"action\":\"UPDATE_LIMITS\",\"limits\":[{\"category\":\"TOTAL\",\"period\":\"DAY\",\"currency\":\"UAH\",\"amountMinor\":-1}]}"))
            mvc.perform(post(BASE + "/{id}/commands", CARD).with(admin).with(csrf()).header("Idempotency-Key", "key")
                            .contentType(MediaType.APPLICATION_JSON).content(change)).andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
    }

    @Test void noBackofficeEndpointPublishesVaultResolutionOrBankCallback() throws Exception {
        var admin = authentication(actor("SUPER_ADMIN"));
        for (String suffix : List.of("/" + CARD + "/pan", "/" + CARD + "/resolve", "/" + CARD + "/result"))
            mvc.perform(post(BASE + suffix).with(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isNotFound());
        verifyNoInteractions(gateway);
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
