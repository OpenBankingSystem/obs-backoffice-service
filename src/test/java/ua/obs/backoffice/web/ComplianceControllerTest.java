package ua.obs.backoffice.web;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.ComplianceGateway;
import ua.obs.compliance.api.v1.*;

@WebMvcTest(ComplianceController.class)
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class ComplianceControllerTest {
    private static final String API = "/api/backoffice/v1/compliance";
    private static final UUID CASE = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    private static final String DECISION = "{\"expectedRevision\":1,\"decision\":\"CLEARED\",\"reason\":\"Інша дата народження\"}";
    @Autowired MockMvc mvc;
    @MockitoBean ComplianceGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @Test void onlySecurityDecidesAndEveryStepIsAudited() throws Exception {
        when(gateway.decide(any(), anyLong(), any(), any())).thenReturn(sample(CaseState.CASE_STATE_CLEARED).setDecidedBy(CASE.toString()).setReason("Інша дата народження").build());
        for (var role : List.of("SUPER_ADMIN", "ADMIN", "REGULATOR", "MANAGER")) mvc.perform(as(role, decision(DECISION))).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        mvc.perform(as("SECURITY", decision(DECISION))).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CLEARED")).andExpect(jsonPath("$.reason").value("Інша дата народження"));
        verify(gateway).decide(CASE, 1, CaseState.CASE_STATE_CLEARED, "Інша дата народження");
        verify(trail).record(anyString(), isNull(), eq("COMPLIANCE_CASE_DECIDE"), eq("SUCCESS"), contains("decision:CLEARED"));
        for (var invalid : List.of(DECISION.replace("CLEARED", "OPEN"), DECISION.replace("Інша дата народження", "так"), DECISION.replace("1,", "0,")))
            mvc.perform(as("SECURITY", decision(invalid))).andExpect(status().isBadRequest());
    }

    @Test void privilegedReadersSeeMatchesAndListState() throws Exception {
        when(gateway.cases(CaseState.CASE_STATE_OPEN, null, 50, null)).thenReturn(ListCasesResponse.newBuilder().addCases(sample(CaseState.CASE_STATE_OPEN)).setNextPageToken("next").build());
        when(gateway.lists()).thenReturn(List.of(SanctionsList.newBuilder().setCode("UN").setRequired(true).setVersion(3).setSubjects(1008).setFresh(true).build()));
        for (var role : List.of("SUPER_ADMIN", "ADMIN", "REGULATOR", "SECURITY"))
            mvc.perform(as(role, get(API + "/cases?state=OPEN"))).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.cases[0].matches[0].list").value("UN")).andExpect(jsonPath("$.cases[0].decidedBy").doesNotExist()).andExpect(jsonPath("$.nextPageToken").value("next"));
        mvc.perform(as("MANAGER", get(API + "/cases"))).andExpect(status().isForbidden());
        mvc.perform(as("SECURITY", get(API + "/lists"))).andExpect(status().isOk()).andExpect(jsonPath("$[0].fresh").value(true));
    }

    private static Case.Builder sample(CaseState state) {
        return Case.newBuilder().setId(CASE.toString()).setClientId(CASE.toString()).setSubjectType("PAYMENT").setSubjectId("p1").setState(state).setRevision(1)
                .setOpenedAt(Timestamp.newBuilder().setSeconds(1)).addParties(Party.newBuilder().setRole("beneficiary").setName("Testan Fictivus"))
                .addMatches(Match.newBuilder().setList("UN").setSourceId("TEi.001").setScore(100));
    }
    private static MockHttpServletRequestBuilder decision(String body) { return post(API + "/cases/" + CASE + "/decision").contentType(MediaType.APPLICATION_JSON).content(body); }
    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf());
    }
}
