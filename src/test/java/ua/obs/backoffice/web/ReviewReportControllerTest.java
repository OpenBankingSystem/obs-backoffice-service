package ua.obs.backoffice.web;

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
import ua.obs.backoffice.infrastructure.grpc.gateway.ReviewReportGateway;
import ua.obs.report.api.v1.*;

@WebMvcTest(ReviewReportController.class)
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class ReviewReportControllerTest {
    private static final String CLIENT = "019d0100-0000-7000-8000-000000000001";
    private static final String COMPANY = ",\"clientId\":\"" + CLIENT + "\"";
    private static final String MARCH = "\"from\":\"2026-03-01\",\"to\":\"2026-03-31\"";
    private static final byte[] CSV = {1, 2, 3};
    @Autowired MockMvc mvc;
    @MockitoBean ReviewReportGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        var at = Timestamp.newBuilder().setSeconds(1_775_000_000L);
        when(gateway.read(any())).thenReturn(ReviewReport.newBuilder().setFrom("2026-03-01").setTo("2026-03-31").setObservedTo(at)
                .addQueues(ReviewQueueSummary.newBuilder().setQueue(ReviewQueue.REVIEW_QUEUE_TICKETS).setOpened(3).setApproved(2).setOpen(1)
                        .setOldestOpenAt(at).setMedianDecisionMillis(5000).setP95DecisionMillis(9000).setTaken(2).setMedianTakenMillis(0))
                .addQueues(ReviewQueueSummary.newBuilder().setQueue(ReviewQueue.REVIEW_QUEUE_FRAUD)).build());
        when(gateway.export(any())).thenReturn(CSV);
    }

    @Test void privilegedReadersGetEveryQueueAndAbsentValuesAreOmitted() throws Exception {
        mvc.perform(request("", "REGULATOR", MARCH)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.queues[0].queue").value("TICKETS")).andExpect(jsonPath("$.queues[0].open").value(1))
                .andExpect(jsonPath("$.queues[0].oldestOpenAt").isString()).andExpect(jsonPath("$.queues[0].medianTakenMillis").value(0))
                .andExpect(jsonPath("$.queues[1].medianDecisionMillis").doesNotExist()).andExpect(jsonPath("$.queues[1].oldestOpenAt").doesNotExist());
        verify(gateway).read(selection().addQueues(ReviewQueue.REVIEW_QUEUE_FRAUD).addQueues(ReviewQueue.REVIEW_QUEUE_MERCHANTS)
                .addQueues(ReviewQueue.REVIEW_QUEUE_SANCTIONS).addQueues(ReviewQueue.REVIEW_QUEUE_TICKETS).build());
        verify(trail).record(anyString(), isNull(), eq("REVIEW_REPORT_READ"), eq("SUCCESS"), contains("clients:all"));
    }

    @Test void managerGetsOnlyTheQueuesOfGrantedSections() throws Exception {
        for (String path : List.of("", ".csv")) mvc.perform(request(path, "MANAGER", MARCH)).andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, "tickets.read")).thenReturn(true);
        mvc.perform(request("", "MANAGER", MARCH)).andExpect(status().isOk());
        mvc.perform(request(".csv", "MANAGER", MARCH + COMPANY)).andExpect(status().isOk()).andExpect(content().bytes(CSV))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"reviews-2026-03-01-2026-03-31.csv\""));
        verify(gateway).read(selection().addQueues(ReviewQueue.REVIEW_QUEUE_TICKETS).build());
        verify(gateway).export(selection().setClientId(CLIENT).addQueues(ReviewQueue.REVIEW_QUEUE_TICKETS).build());
        verify(trail).record(anyString(), isNull(), eq("REVIEW_REPORT_EXPORT"), eq("SUCCESS"), contains("client:" + CLIENT));
    }

    @Test void periodsAreLimitedAndQueuesCannotBeRequested() throws Exception {
        for (String invalid : List.of("\"from\":\"2026-03-01\",\"to\":\"2026-04-01\"", "\"from\":\"2026-03-01\"",
                "\"from\":\"2025-01-01\",\"to\":\"2026-01-02\"" + COMPANY, MARCH + ",\"queues\":[\"FRAUD\"]"))
            for (String path : List.of("", ".csv")) mvc.perform(request(path, "SECURITY", invalid)).andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
    }

    private static ReviewReportRequest.Builder selection() {
        return ReviewReportRequest.newBuilder().setFrom("2026-03-01").setTo("2026-03-31");
    }

    private MockHttpServletRequestBuilder request(String suffix, String role, String fields) {
        return post("/api/backoffice/v1/reports/reviews" + suffix).with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{" + fields + "}");
    }
}
