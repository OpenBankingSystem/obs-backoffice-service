package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.google.protobuf.Timestamp;
import java.nio.charset.StandardCharsets;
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
import ua.obs.backoffice.application.service.AuditTrail;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.grpc.gateway.ActivityReportGateway;
import ua.obs.report.api.v1.*;

@WebMvcTest(value = ActivityReportController.class, properties = "backoffice.activity-scopes="
        + "099b51f7-ce7d-4628-9dba-e53a1e9e6607:company:019d0100-0000-7000-8000-000000000001,"
        + "099b51f7-ce7d-4628-9dba-e53a1e9e6607:user:019d0100-0000-7000-8000-000000000002")
@Import({PaymentBackofficeControllerTest.MethodSecurity.class, BusinessAudit.class})
class ActivityReportControllerTest {
    private static final String API = "/api/backoffice/v1/reports/activity";
    private static final String CLIENT = "019d0100-0000-7000-8000-000000000001";
    private static final String USER = "019d0100-0000-7000-8000-000000000002";
    private static final String OTHER = "019d0100-0000-7000-8000-000000000003";
    private static final String COMPANY = "\"clientId\":\"" + CLIENT + "\"";
    private static final String CUSTOMER = "\"userId\":\"" + USER + "\"";
    private static final String PERIOD = "\"from\":\"2026-03-29\",\"to\":\"2026-03-29\"";
    private static final byte[] CSV = "\uFEFFДата;Подія\r\n".getBytes(StandardCharsets.UTF_8);
    private static final String GRANT = "reports.activity.read";
    @Autowired MockMvc mvc;
    @MockitoBean ActivityReportGateway gateway;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @BeforeEach void setup() {
        Instant instant = Instant.parse("2026-03-29T05:00:00.123456Z");
        var at = Timestamp.newBuilder().setSeconds(instant.getEpochSecond()).setNanos(instant.getNano());
        when(gateway.read(any())).thenReturn(ActivityReport.newBuilder().setClientId(CLIENT).setUserId(USER)
                .setFrom("2026-03-29").setTo("2026-03-29").setEvents(17).setActiveUsers(1)
                .setLogins(0).setProfileAccesses(2).setFirstOccurredAt(at).setLastOccurredAt(at)
                .addCounts(ActivityCount.newBuilder().setAction("PROFILE_ACCESS_ISSUED").setOutcome("SUCCESS").setEvents(2))
                .addRows(ActivityRow.newBuilder().setAction("PROFILE_ACCESS_ISSUED").setOutcome("SUCCESS").setChannel("WEB")
                        .setOccurredAt(at).setUserId(USER).setClientId(CLIENT).setIpAddress("192.0.2.1"))
                .setNextPageToken("next").build());
        when(gateway.export(any())).thenReturn(CSV);
    }

    @Test void fullPeriodCountersAndPageContractAreExplicitAndReadIsAudited() throws Exception {
        String args = COMPANY + "," + CUSTOMER + ",\"size\":200,\"pageToken\":\"opaque\"";
        mvc.perform(request("", "REGULATOR", args))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.clientId").value(CLIENT)).andExpect(jsonPath("$.userId").value(USER))
                .andExpect(jsonPath("$.events").isNumber()).andExpect(jsonPath("$.events").value(17))
                .andExpect(jsonPath("$.activeUsers").value(1)).andExpect(jsonPath("$.logins").value(0))
                .andExpect(jsonPath("$.profileAccesses").value(2))
                .andExpect(jsonPath("$.counts[0].events").value(2))
                .andExpect(jsonPath("$.firstOccurredAt").value("2026-03-29T05:00:00.123456Z"))
                .andExpect(jsonPath("$.rows[0].occurredAt").value("2026-03-29T05:00:00.123456Z"))
                .andExpect(jsonPath("$.rows[0].ipAddress").value("192.0.2.1"))
                .andExpect(jsonPath("$.rows[0].deviceId").doesNotExist())
                .andExpect(jsonPath("$.nextPageToken").value("next"));
        var sent = ArgumentCaptor.forClass(ActivityReportRequest.class);
        verify(gateway).read(sent.capture());
        assertThat(sent.getValue()).isEqualTo(ActivityReportRequest.newBuilder().setClientId(CLIENT).setUserId(USER)
                .setFrom("2026-03-29").setTo("2026-03-29").setSize(200).setPageToken("opaque").build());
        verify(trail).record(anyString(), isNull(), eq("ACTIVITY_REPORT_READ"), eq("SUCCESS"), contains("client:" + CLIENT + " user:" + USER));
    }

    @Test void onlyDesignatedPrivilegedReadersHaveUnscopedAccessToEitherFormat() throws Exception {
        for (String role : List.of("SUPER_ADMIN", "REGULATOR", "SECURITY")) {
            mvc.perform(request("", role, COMPANY.replace(CLIENT, OTHER))).andExpect(status().isOk());
            mvc.perform(request(".csv", role, CUSTOMER.replace(USER, OTHER))).andExpect(status().isOk());
        }
        for (String path : List.of("", ".csv"))
            mvc.perform(request(path, "ADMIN", COMPANY)).andExpect(status().isForbidden());
        verifyNoInteractions(grants);
        verify(gateway, times(3)).read(any());
        verify(gateway, times(3)).export(any());
    }

    @Test void managerNeedsMatchingScopeAndLiveGrantForBothFormatsIncludingEveryPage() throws Exception {
        for (String path : List.of("", ".csv"))
            mvc.perform(request(path, "MANAGER", COMPANY)).andExpect(status().isForbidden());
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, GRANT)).thenReturn(true);
        for (String path : List.of("", ".csv")) {
            for (String denied : List.of(COMPANY.replace(CLIENT, OTHER), CUSTOMER.replace(USER, OTHER),
                    COMPANY.replace(CLIENT, OTHER) + "," + CUSTOMER, CUSTOMER.replace(USER, CLIENT)))
                mvc.perform(request(path, "MANAGER", denied)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(gateway);
        for (String path : List.of("", ".csv")) {
            for (String allowed : List.of(COMPANY, CUSTOMER, COMPANY + "," + CUSTOMER.replace(USER, OTHER)))
                mvc.perform(request(path, "MANAGER", allowed)).andExpect(status().isOk());
        }
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE, GRANT)).thenReturn(false);
        mvc.perform(request("", "MANAGER", COMPANY + ",\"pageToken\":\"next\"")).andExpect(status().isForbidden());
        mvc.perform(request(".csv", "MANAGER", COMPANY)).andExpect(status().isForbidden());
        verify(gateway, times(3)).read(any());
        verify(gateway, times(3)).export(any());
    }

    @Test void csvIsAnAuditedAttachmentWithNoCachingAndExplicitLimitErrors() throws Exception {
        mvc.perform(request(".csv", "SECURITY", CUSTOMER)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"activity-2026-03-29-2026-03-29.csv\""))
                .andExpect(content().contentType("text/csv;charset=UTF-8")).andExpect(content().bytes(CSV));
        verify(gateway).export(ActivityReportRequest.newBuilder().setUserId(USER)
                .setFrom("2026-03-29").setTo("2026-03-29").build());
        verify(trail).record(anyString(), isNull(), eq("ACTIVITY_REPORT_EXPORT"), eq("SUCCESS"), contains("user:" + USER));
        when(gateway.export(any())).thenThrow(new BackofficeProblem(413, "REPORT_TOO_LARGE"));
        mvc.perform(request(".csv", "SECURITY", CUSTOMER)).andExpect(status().is(413))
                .andExpect(jsonPath("$.code").value("REPORT_TOO_LARGE"));
    }

    @Test void noUnboundedRequestsSubmittedEmployeeOrCsvPagination() throws Exception {
        for (String path : List.of("", ".csv")) {
            for (String invalid : List.of(PERIOD, COMPANY, COMPANY + "," + PERIOD + ",\"employeeId\":\"" + USER + "\"",
                    COMPANY + ",\"from\":\"2026-04-01\",\"to\":\"2026-03-01\"",
                    COMPANY + ",\"from\":\"2026-01-01\",\"to\":\"2027-01-02\"",
                    COMPANY + ",\"from\":\"2026-02-30\",\"to\":\"2026-03-01\""))
                mvc.perform(body(path, "SECURITY", invalid)).andExpect(status().isBadRequest());
        }
        for (String invalid : List.of("\"size\":201", "\"size\":0", "\"pageToken\":\" \""))
            mvc.perform(request("", "SECURITY", COMPANY + "," + invalid)).andExpect(status().isBadRequest());
        for (String invalid : List.of("\"size\":50", "\"pageToken\":\"next\""))
            mvc.perform(request(".csv", "SECURITY", CUSTOMER + "," + invalid)).andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
    }

    private MockHttpServletRequestBuilder request(String suffix, String role, String args) {
        return body(suffix, role, PERIOD + "," + args);
    }

    private MockHttpServletRequestBuilder body(String suffix, String role, String fields) {
        return post(API + suffix).with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{" + fields + "}");
    }
}
