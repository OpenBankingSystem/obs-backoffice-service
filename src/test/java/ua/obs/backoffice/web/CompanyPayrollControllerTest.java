package ua.obs.backoffice.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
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
import ua.obs.backoffice.domain.repository.EmployeePermissionRepository;
import ua.obs.backoffice.infrastructure.http.PayrollManagementGateway;
import ua.obs.backoffice.web.model.PayrollModels.*;

@WebMvcTest(CompanyPayrollController.class)
@Import(PaymentBackofficeControllerTest.MethodSecurity.class)
class CompanyPayrollControllerTest {
    static final UUID COMPANY = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID PROJECT = UUID.fromString("019d0100-0000-7000-8000-000000000002");
    static final UUID EMPLOYEE = UUID.fromString("019d0100-0000-7000-8000-000000000003");
    static final UUID RUN = UUID.fromString("019d0100-0000-7000-8000-000000000004");
    static final String BASE = "/api/backoffice/v1/companies/" + COMPANY + "/payroll/projects";
    static final String PROJECT_PATH = BASE + "/" + PROJECT;
    static final String EMPLOYEE_PATH = PROJECT_PATH + "/employees/" + EMPLOYEE;
    @Autowired MockMvc mvc;
    @MockitoBean PayrollManagementGateway payroll;
    @MockitoBean AuditTrail trail;
    @MockitoBean EmployeePermissionRepository grants;
    @MockitoBean ua.obs.backoffice.audit.AuditTrail centralAudit;

    @Test void privilegedReadersCanViewProjectsEmployeesTimeReportsRunsAndPaymentDelivery() throws Exception {
        for (String role : List.of("ADMIN","SUPER_ADMIN","SECURITY","REGULATOR")) {
            var actor = authentication(PaymentBackofficeControllerTest.actor(role));
            for (String route : List.of(BASE,PROJECT_PATH,PROJECT_PATH + "/employees",EMPLOYEE_PATH,
                    EMPLOYEE_PATH + "/time-entries?from=2026-10-01&to=2026-10-31",EMPLOYEE_PATH + "/reports",
                    EMPLOYEE_PATH + "/reports/2026-10",PROJECT_PATH + "/runs",PROJECT_PATH + "/runs/" + RUN,
                    PROJECT_PATH + "/runs/" + RUN + "/payments"))
                mvc.perform(get(route).with(actor)).andExpect(status().isOk());
        }
        verify(payroll,times(4)).timeEntries(COMPANY,PROJECT,EMPLOYEE,LocalDate.of(2026,10,1),LocalDate.of(2026,10,31),100,0);
        verify(payroll,times(4)).report(COMPANY,PROJECT,EMPLOYEE,YearMonth.of(2026,10));
        verify(payroll,times(4)).payments(COMPANY,PROJECT,RUN);
    }

    @Test void managerGrantIsCheckedOnEveryReadAndCannotAuthorizePayrollChanges() throws Exception {
        var manager = authentication(PaymentBackofficeControllerTest.actor("MANAGER"));
        mvc.perform(get(BASE).with(manager)).andExpect(status().isForbidden());
        verifyNoInteractions(payroll);
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE,"payroll.read")).thenReturn(true);
        mvc.perform(get(BASE).with(manager)).andExpect(status().isOk());
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE,"payroll.read")).thenReturn(false);
        mvc.perform(get(PROJECT_PATH).with(manager)).andExpect(status().isForbidden());
        when(grants.existsByEmployeeIdAndPermissionCode(PaymentBackofficeControllerTest.EMPLOYEE,"payroll.manage")).thenReturn(true);
        for (String role : List.of("MANAGER","SECURITY","REGULATOR")) {
            mvc.perform(write(patch(EMPLOYEE_PATH + "/compensation"),role,"{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":100}}"))
                    .andExpect(status().isForbidden());
            mvc.perform(write(post(PROJECT_PATH + "/runs/" + RUN + "/finalize"),role,"{\"expectedRevision\":1}"))
                    .andExpect(status().isForbidden());
        }
        verify(payroll,never()).compensation(any(),any(),any(),anyString(),any());
        verify(payroll,never()).finalizeRun(any(),any(),any(),anyString(),any());
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    @Test void administratorsForwardTypedCompensationReportsCalculationAndFinalizationWithExactRevisions() throws Exception {
        var edit = ArgumentCaptor.forClass(Edit.class);
        for (String role : List.of("ADMIN","SUPER_ADMIN")) {
            mvc.perform(write(patch(EMPLOYEE_PATH + "/compensation"),role,"{\"expectedRevision\":\"9007199254740993\",\"details\":{\"type\":\"HOURLY\",\"rateMinor\":\"9007199254740993\"}}"))
                    .andExpect(status().isOk());
            mvc.perform(write(put(EMPLOYEE_PATH + "/time-entries/2026-10-01"),role,"{\"expectedRevision\":0,\"details\":{\"date\":\"2026-10-01\",\"workedMinutes\":480,\"plannedMinutes\":480,\"externalReference\":\"time-1\"}}"))
                    .andExpect(status().isOk());
            mvc.perform(write(put(EMPLOYEE_PATH + "/reports/2026-10"),role,"{\"expectedRevision\":0,\"details\":" + reportJson() + "}"))
                    .andExpect(status().isOk());
            mvc.perform(write(put(PROJECT_PATH + "/reports"),role,"{\"reports\":[{\"employeeId\":\"" + EMPLOYEE + "\",\"expectedRevision\":0,\"details\":" + reportJson() + "}]}"))
                    .andExpect(status().isOk());
            mvc.perform(write(post(PROJECT_PATH + "/runs"),role,"{\"period\":\"2026-10\",\"paymentDate\":\"2026-10-31\",\"documentNumber\":\"Payroll-10\",\"employeeIds\":[\"" + EMPLOYEE + "\"]}"))
                    .andExpect(status().isOk());
            mvc.perform(write(post(PROJECT_PATH + "/runs/" + RUN + "/finalize"),role,"{\"expectedRevision\":\"9007199254740993\"}"))
                    .andExpect(status().isOk());
        }
        verify(payroll,times(2)).compensation(eq(COMPANY),eq(PROJECT),eq(EMPLOYEE),eq("payroll-key"),edit.capture());
        var request = (Edit<Compensation>) edit.getValue();
        assertThat(request.expectedRevision()).isEqualTo(9007199254740993L);
        assertThat(request.details()).isInstanceOf(Compensation.class);
        assertThat(request.details().rateMinor()).isEqualTo(9007199254740993L);
        verify(payroll,times(2)).calculate(eq(COMPANY),eq(PROJECT),eq("payroll-key"),any(Calculate.class));
        verify(payroll,times(2)).finalizeRun(COMPANY,PROJECT,RUN,"payroll-key",new Finalize(9007199254740993L));
    }

    @Test void returnsTypedRunAndPaymentMoneyAsDecimalStrings() throws Exception {
        var totals = new Totals(Long.MAX_VALUE,1,2,3,4,5,6,7,8,9);
        var run = new Run(YearMonth.of(2026,10),LocalDate.of(2026,10,31),"Payroll-10",RunState.FINALIZED,9007199254740993L,null,null,List.of(),totals,RUN);
        when(payroll.run(COMPANY,PROJECT,RUN)).thenReturn(new RecordView<>(RUN,PROJECT,null,"RUN",9007199254740993L,run,null,null));
        mvc.perform(get(PROJECT_PATH + "/runs/" + RUN).with(authentication(PaymentBackofficeControllerTest.actor("ADMIN"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value("9007199254740993"))
                .andExpect(jsonPath("$.details.projectRevision").value("9007199254740993"))
                .andExpect(jsonPath("$.details.totals.grossMinor").value("9223372036854775807"))
                .andExpect(jsonPath("$.details.state").value("FINALIZED"));
        when(payroll.payments(COMPANY,PROJECT,RUN)).thenReturn(List.of(new Payment(RUN,RUN,EMPLOYEE,"PAYROLL_SALARY",Long.MAX_VALUE,RUN,9007199254740993L,"DRAFT","DELIVERED",1,null,null)));
        mvc.perform(get(PROJECT_PATH + "/runs/" + RUN + "/payments").with(authentication(PaymentBackofficeControllerTest.actor("ADMIN"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].amountMinor").value("9223372036854775807"))
                .andExpect(jsonPath("$[0].paymentRevision").value("9007199254740993"));
    }

    @Test void rejectsHiddenActorIdentityAndServerFieldsMalformedModelsAndPagingBeforeGateway() throws Exception {
        for (String body : List.of(
                "{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":100},\"clientId\":\"" + COMPANY + "\"}",
                "{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":100},\"actor\":\"forged\"}",
                "{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":100},\"employeeId\":\"" + EMPLOYEE + "\"}",
                "{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":100},\"idempotencyKey\":\"forged\"}",
                "{\"details\":{\"type\":\"FIXED\",\"rateMinor\":100}}", "{\"expectedRevision\":1}",
                "{\"expectedRevision\":1,\"details\":{\"type\":\"OTHER\",\"rateMinor\":100}}",
                "{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":\"1.5\"}}",
                "{\"expectedRevision\":1,\"details\":{\"type\":\"FIXED\",\"rateMinor\":0}}"))
            mvc.perform(write(patch(EMPLOYEE_PATH + "/compensation"),"ADMIN",body)).andExpect(status().isBadRequest());
        mvc.perform(write(put(PROJECT_PATH + "/reports"),"ADMIN","{\"reports\":[]}")).andExpect(status().isBadRequest());
        mvc.perform(write(post(PROJECT_PATH + "/runs/" + RUN + "/finalize"),"ADMIN","{\"expectedRevision\":0}")).andExpect(status().isBadRequest());
        for (String query : List.of("size=501","size=0","page=-1","page=1000001"))
            mvc.perform(get(BASE + "?" + query).with(authentication(PaymentBackofficeControllerTest.actor("ADMIN")))).andExpect(status().isBadRequest());
        verifyNoInteractions(payroll);
    }

    private static String reportJson() {
        return "{\"period\":\"2026-10\",\"basis\":\"MONTHLY\",\"appliedCompensation\":{\"type\":\"FIXED\",\"rateMinor\":100},\"work\":{\"workedMinutes\":100,\"plannedMinutes\":100,\"bonusMinor\":0,\"adjustmentsMinor\":0,\"advancesPaidMinor\":0},\"externalReference\":\"report-10\"}";
    }
    private static MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request,String role,String body) {
        return request.with(authentication(PaymentBackofficeControllerTest.actor(role))).with(csrf())
                .header("Idempotency-Key","payroll-key").contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
