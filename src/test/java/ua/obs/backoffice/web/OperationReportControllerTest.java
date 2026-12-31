package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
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
import ua.obs.backoffice.infrastructure.grpc.gateway.OperationReportGateway;
import ua.obs.report.api.v1.*;

@WebMvcTest(OperationReportController.class)
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class OperationReportControllerTest {
    private static final String CLIENT = "019d0100-0000-7000-8000-000000000001";
    private static final String COMPANY = ",\"clientId\":\"" + CLIENT + "\"";
    private static final String MARCH = "\"kind\":\"DEPOSIT\",\"from\":\"2026-03-01\",\"to\":\"2026-03-31\"";
    private static final byte[] CSV = {1, 2, 3};
    @Autowired MockMvc mvc;
    @MockitoBean OperationReportGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        when(gateway.read(any())).thenReturn(OperationReport.newBuilder().setKind(OperationKind.OPERATION_KIND_DEPOSIT).setFrom("2026-03-01").setTo("2026-03-31")
                .setCreated(2).setExecuted(1).setNotSubmitted(1).setObservedTo(Timestamp.newBuilder().setSeconds(1_775_000_000L))
                .addStages(OperationStage.newBuilder().setStage("EXECUTED").setOperations(1).setMedianMillis(0).setP95Millis(9800))
                .addStages(OperationStage.newBuilder().setStage("READY"))
                .addFailures(OperationFailure.newBuilder().setAction("PAYMENT_BANK_REJECTED").setOutcome("FAILED")
                        .setReasonCode("BANK_REJECTED").setEvents(3).setOperations(2)).build());
        when(gateway.export(any())).thenReturn(CSV);
    }

    @Test void totalsForTheWholeBankAreAuditedAndMissingDurationsOmitted() throws Exception {
        mvc.perform(request("", "SECURITY", MARCH)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.kind").value("DEPOSIT")).andExpect(jsonPath("$.clientId").doesNotExist()).andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.rejected").value(0)).andExpect(jsonPath("$.observedTo").isString())
                .andExpect(jsonPath("$.stages[0].medianMillis").value(0)).andExpect(jsonPath("$.stages[0].p95Millis").value(9800))
                .andExpect(jsonPath("$.stages[1].medianMillis").doesNotExist())
                .andExpect(jsonPath("$.failures[0].reasonCode").value("BANK_REJECTED"));
        verify(gateway).read(OperationReportRequest.newBuilder().setKind(OperationKind.OPERATION_KIND_DEPOSIT).setFrom("2026-03-01").setTo("2026-03-31").build());
        verify(trail).record(anyString(), isNull(), eq("OPERATION_REPORT_READ"), eq("SUCCESS"), contains("clients:all"));
    }

    @Test void csvOfOneCompanyIsAnAuditedAttachment() throws Exception {
        mvc.perform(request(".csv", "ADMIN", MARCH + COMPANY)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(content().bytes(CSV))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"deposit-2026-03-01-2026-03-31.csv\""));
        verify(gateway).export(OperationReportRequest.newBuilder().setKind(OperationKind.OPERATION_KIND_DEPOSIT).setClientId(CLIENT).setFrom("2026-03-01").setTo("2026-03-31").build());
        verify(trail).record(anyString(), isNull(), eq("OPERATION_REPORT_EXPORT"), eq("SUCCESS"), contains("client:" + CLIENT));
    }

    @Test void managerNeedsThePaymentsGrantForBothFormats() throws Exception {
        for (String path : List.of("", ".csv"))
            mvc.perform(request(path, "MANAGER", MARCH)).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, "payments.read")).thenReturn(true);
        for (String path : List.of("", ".csv"))
            mvc.perform(request(path, "MANAGER", MARCH)).andExpect(status().isOk());
    }

    @Test void wholeBankIsLimitedToAMonthAndACompanyToAYear() throws Exception {
        String longer = "\"kind\":\"PAYMENT\",\"from\":\"2026-03-01\",\"to\":\"2026-04-01\"";
        for (String invalid : List.of(longer, MARCH.replace("DEPOSIT", "LOAN"), MARCH.replace("\"kind\":\"DEPOSIT\",", ""), "\"kind\":\"PAYMENT\",\"from\":\"2026-03-01\"", "\"kind\":\"PAYMENT\",\"from\":\"2026-03-02\",\"to\":\"2026-03-01\"",
                "\"kind\":\"PAYMENT\",\"from\":\"2025-01-01\",\"to\":\"2026-01-02\"" + COMPANY, MARCH + ",\"employeeId\":\"" + CLIENT + "\""))
            for (String path : List.of("", ".csv"))
                mvc.perform(request(path, "SECURITY", invalid)).andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
        mvc.perform(request("", "SECURITY", longer + COMPANY)).andExpect(status().isOk());
        assertThat(mockingDetails(gateway).getInvocations()).hasSize(1);
    }

    private MockHttpServletRequestBuilder request(String suffix, String role, String fields) {
        return post("/api/backoffice/v1/reports/operations" + suffix).with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{" + fields + "}");
    }
}
