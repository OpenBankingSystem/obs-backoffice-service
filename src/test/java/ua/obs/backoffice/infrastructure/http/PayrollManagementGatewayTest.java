package ua.obs.backoffice.infrastructure.http;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.web.model.PayrollModels.*;

class PayrollManagementGatewayTest {
    static final UUID COMPANY = UUID.fromString("019d0100-0000-7000-8000-000000000001");
    static final UUID PROJECT = UUID.fromString("019d0100-0000-7000-8000-000000000002");
    static final UUID EMPLOYEE = UUID.fromString("019d0100-0000-7000-8000-000000000003");
    static final UUID RUN = UUID.fromString("019d0100-0000-7000-8000-000000000004");
    static final UUID OTHER = UUID.fromString("019d0100-0000-7000-8000-000000000005");
    static final LocalDate DATE = LocalDate.of(2026,10,1);
    static final YearMonth PERIOD = YearMonth.of(2026,10);
    static final String BASE = "/internal/v1/clients/" + COMPANY + "/payroll/projects";
    BusinessHttpClients clients;
    BusinessAudit audit;
    PayrollManagementGateway payroll;
    final AtomicReference<Object> result = new AtomicReference<>();
    final AtomicReference<Invocation> captured = new AtomicReference<>();
    record Invocation(String method,String path,String key,Object body) { }

    @SuppressWarnings("unchecked")
    @BeforeEach void setup() {
        clients = mock(BusinessHttpClients.class);
        audit = mock(BusinessAudit.class);
        when(audit.execute(anyString(),anyString(),any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(2)).get());
        when(clients.get(eq("payroll"),anyString(),any(TypeReference.class))).thenAnswer(call -> {
            captured.set(new Invocation("GET",call.getArgument(1),null,null)); return result.get();
        });
        when(clients.write(eq("payroll"),anyString(),anyString(),anyString(),any(),any(TypeReference.class))).thenAnswer(call -> {
            captured.set(new Invocation(call.getArgument(1),call.getArgument(2),call.getArgument(3),call.getArgument(4))); return result.get();
        });
        payroll = new PayrollManagementGateway(clients,audit);
    }

    @Test void readsEveryRecordTypeFromCompanyProjectAndEmployeeScopedOwnerRoutes() {
        var project = view(PROJECT,null,"PROJECT",project());
        result.set(List.of(project)); assertThat(payroll.projects(COMPANY,25,2)).containsExactly(project);
        path("GET",BASE + "?size=25&page=2");
        result.set(project); payroll.project(COMPANY,PROJECT); path("GET",BASE + "/" + PROJECT);
        var employee = view(EMPLOYEE,EMPLOYEE,"EMPLOYEE",employee());
        result.set(List.of(employee)); payroll.employees(COMPANY,PROJECT,25,2); path("GET",BASE + "/" + PROJECT + "/employees?size=25&page=2");
        result.set(employee); payroll.employee(COMPANY,PROJECT,EMPLOYEE); path("GET",employeePath());
        var time = view(OTHER,EMPLOYEE,"TIME_ENTRY",new TimeEntry(DATE,480,480,"time",null));
        result.set(List.of(time)); payroll.timeEntries(COMPANY,PROJECT,EMPLOYEE,DATE,DATE.plusDays(2),25,2);
        path("GET",employeePath() + "/time-entries?size=25&page=2&from=2026-10-01&to=2026-10-03");
        var report = view(OTHER,EMPLOYEE,"MONTH_REPORT",report());
        result.set(List.of(report)); payroll.reports(COMPANY,PROJECT,EMPLOYEE,25,2); path("GET",employeePath() + "/reports?size=25&page=2");
        result.set(report); payroll.report(COMPANY,PROJECT,EMPLOYEE,PERIOD); path("GET",employeePath() + "/reports/2026-10");
        var run = view(RUN,null,"RUN",run());
        result.set(List.of(run)); payroll.runs(COMPANY,PROJECT,25,2); path("GET",BASE + "/" + PROJECT + "/runs?size=25&page=2");
        result.set(run); payroll.run(COMPANY,PROJECT,RUN); path("GET",BASE + "/" + PROJECT + "/runs/" + RUN);
        result.set(List.of(new Payment(OTHER,RUN,EMPLOYEE,"PAYROLL_SALARY",9007199254740993L,OTHER,3L,"DRAFT","DELIVERED",1,null,null)));
        assertThat(payroll.payments(COMPANY,PROJECT,RUN).getFirst().amountMinor()).isEqualTo(9007199254740993L);
        path("GET",BASE + "/" + PROJECT + "/runs/" + RUN + "/payments");
    }

    @Test void mutationsForwardTypedPayloadRevisionAndStableKeyAcrossAllOwnerOperations() {
        var project = view(PROJECT,null,"PROJECT",project());
        result.set(project); payroll.createProject(COMPANY,"create-project",project()); path("POST",BASE);
        assertThat(captured.get().key()).isEqualTo("create-project");
        var projectEdit = new Edit<>(9007199254740993L,project());
        payroll.updateProject(COMPANY,PROJECT,"update-project",projectEdit); path("PUT",BASE + "/" + PROJECT);
        assertThat(captured.get().body()).isSameAs(projectEdit);
        var employee = view(EMPLOYEE,EMPLOYEE,"EMPLOYEE",employee());
        result.set(employee); payroll.createEmployee(COMPANY,PROJECT,"create-employee",employee()); path("POST",BASE + "/" + PROJECT + "/employees");
        payroll.updateEmployee(COMPANY,PROJECT,EMPLOYEE,"employee",new Edit<>(1L,employee())); path("PUT",employeePath());
        var compensation = new Edit<>(1L,new Compensation(CompensationType.HOURLY,9007199254740993L));
        payroll.compensation(COMPANY,PROJECT,EMPLOYEE,"compensation",compensation); path("PATCH",employeePath() + "/compensation");
        assertThat(captured.get().body()).isSameAs(compensation);
        result.set(view(OTHER,EMPLOYEE,"TIME_ENTRY",new TimeEntry(DATE,480,480,"time",null)));
        payroll.updateTime(COMPANY,PROJECT,EMPLOYEE,DATE,"time",new Edit<>(0L,new TimeEntry(DATE,480,480,"time",null)));
        path("PUT",employeePath() + "/time-entries/2026-10-01");
        result.set(view(OTHER,EMPLOYEE,"MONTH_REPORT",report()));
        payroll.updateReport(COMPANY,PROJECT,EMPLOYEE,PERIOD,"report",new Edit<>(0L,report())); path("PUT",employeePath() + "/reports/2026-10");
        var batch = new Reports(List.of(new ReportItem(EMPLOYEE,0L,report())));
        result.set(List.of(view(OTHER,EMPLOYEE,"MONTH_REPORT",report())));
        payroll.batchReports(COMPANY,PROJECT,"batch",batch); path("PUT",BASE + "/" + PROJECT + "/reports");
        assertThat(captured.get().body()).isSameAs(batch);
        result.set(view(RUN,null,"RUN",run()));
        payroll.calculate(COMPANY,PROJECT,"calculate",new Calculate(PERIOD,DATE.plusDays(30),"Payroll-10",List.of(EMPLOYEE)));
        path("POST",BASE + "/" + PROJECT + "/runs");
        payroll.finalizeRun(COMPANY,PROJECT,RUN,"finalize",new Finalize(9007199254740993L));
        path("POST",BASE + "/" + PROJECT + "/runs/" + RUN + "/finalize");
        assertThat(((Finalize) captured.get().body()).expectedRevision()).isEqualTo(9007199254740993L);
    }

    @Test void rejectsDateAndPeriodMismatchesDuplicateReportsAndInvalidPagingBeforeCallingPayroll() {
        problem(400,() -> payroll.projects(COMPANY,501,0));
        problem(400,() -> payroll.projects(COMPANY,1,-1));
        problem(400,() -> payroll.project(UUID.randomUUID(),PROJECT));
        problem(400,() -> payroll.timeEntries(COMPANY,PROJECT,EMPLOYEE,DATE,DATE.minusDays(1),100,0));
        problem(400,() -> payroll.updateTime(COMPANY,PROJECT,EMPLOYEE,DATE.plusDays(1),"time",new Edit<>(0L,new TimeEntry(DATE,480,480,"time",null))));
        problem(400,() -> payroll.updateReport(COMPANY,PROJECT,EMPLOYEE,PERIOD.plusMonths(1),"report",new Edit<>(0L,report())));
        problem(400,() -> payroll.batchReports(COMPANY,PROJECT,"batch",new Reports(List.of(new ReportItem(EMPLOYEE,0L,report()),new ReportItem(EMPLOYEE,0L,report())))));
        problem(400,() -> payroll.calculate(COMPANY,PROJECT,"calculate",new Calculate(PERIOD,DATE,"Payroll",List.of(EMPLOYEE,EMPLOYEE))));
        problem(400,() -> payroll.finalizeRun(COMPANY,PROJECT,RUN,"finalize",new Finalize(0L)));
        problem(400,() -> payroll.compensation(COMPANY,PROJECT,EMPLOYEE,"change",new Edit<>(null,new Compensation(CompensationType.FIXED,100))));
        verifyNoInteractions(clients);
    }

    @Test void refusesForeignProjectEmployeeRunAndRecordKindsInOwnerResponses() {
        result.set(new RecordView<>(EMPLOYEE,OTHER,EMPLOYEE,"EMPLOYEE",1L,employee(),null,null));
        problem(503,() -> payroll.employee(COMPANY,PROJECT,EMPLOYEE));
        result.set(new RecordView<>(EMPLOYEE,PROJECT,OTHER,"EMPLOYEE",1L,employee(),null,null));
        problem(503,() -> payroll.employee(COMPANY,PROJECT,EMPLOYEE));
        result.set(new RecordView<>(OTHER,PROJECT,null,"RUN",1L,run(),null,null));
        problem(503,() -> payroll.run(COMPANY,PROJECT,RUN));
        result.set(new RecordView<>(PROJECT,PROJECT,null,"OWNER_SECRET",1L,project(),null,null));
        problem(503,() -> payroll.project(COMPANY,PROJECT));
        result.set(List.of(new Payment(OTHER,OTHER,EMPLOYEE,"PAYROLL_SALARY",100,null,null,null,"PENDING",0,null,null)));
        problem(503,() -> payroll.payments(COMPANY,PROJECT,RUN));
    }

    @Test void typedRunEnvelopePreservesNestedExactMoneyAndDropsFutureOwnerFields() throws Exception {
        var mapper = JsonMapper.builder().disable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        ObjectNode source;
        try (var fixture = getClass().getResourceAsStream("/payroll/owner-run.json")) {
            source = (ObjectNode) mapper.readTree(fixture);
        }
        // Preserve the complete owner snapshot, while exercising integer precision at the transport boundary.
        source.put("revision",9007199254740993L);
        ((ObjectNode) source.get("details")).put("projectRevision",9007199254740993L);
        ((ObjectNode) source.get("details").get("totals")).put("grossMinor",Long.MAX_VALUE);
        RecordView<Run> response = mapper.readValue(mapper.writeValueAsBytes(source),new TypeReference<>() { });
        assertThat(response.details()).isInstanceOf(Run.class);
        assertThat(response.details().totals().grossMinor()).isEqualTo(Long.MAX_VALUE);
        assertThat(response.details().taxPolicy().id()).isEqualTo(UUID.fromString("019d0100-0000-7000-8000-000000000006"));
        assertThat(response.details().lines().getFirst().calculation().incomeTaxMinor()).isEqualTo(360000L);
        assertThat(response.details().lines().getFirst().employee().taxProfile().primaryEmployment()).isTrue();
        String outgoing = mapper.writeValueAsString(response);
        assertThat(outgoing).contains("\"revision\":\"9007199254740993\"","\"projectRevision\":\"9007199254740993\"","\"grossMinor\":\"9223372036854775807\"");
        assertThat(outgoing).doesNotContain("internalReceipt","internalOwnerFlag","private");
    }

    private void path(String method,String expected) { assertThat(captured.get().method()).isEqualTo(method); assertThat(captured.get().path()).isEqualTo(expected); }
    private static String employeePath() { return BASE + "/" + PROJECT + "/employees/" + EMPLOYEE; }
    private static <T> RecordView<T> view(UUID record,UUID employee,String kind,T details) { return new RecordView<>(record,PROJECT,employee,kind,1L,details,null,null); }
    static Project project() {
        var payee = new Payee("Tax recipient","01234567","UA12345678901234567890123456789","Bank","11010100");
        return new Project("Company","01234567","BANK",null,"Contract",DATE,OTHER,null,null,payee,payee,payee);
    }
    static Employee employee() {
        return new Employee("employee-1",null,"1","Employee","0123456789",null,DATE,null,null,null,
                "UA12345678901234567890123456789","Bank",null,null,null,new Compensation(CompensationType.FIXED,100),
                new EmployeeTaxProfile(ContributionCategory.STANDARD,true,true,true,null,null),true);
    }
    static MonthlyReport report() {
        return new MonthlyReport(PERIOD,ReportBasis.MONTHLY,new Compensation(CompensationType.FIXED,100),
                new WorkSummary(100,100,0,0,0,null,null),new AlreadyPaidTaxes(0,0,0),List.of(),"report",null);
    }
    static Run run() { return new Run(PERIOD,DATE.plusDays(30),"Payroll-10",RunState.CALCULATED,1,project(),null,List.of(),null,null); }
    private static void problem(int status,Runnable call) { assertThatThrownBy(call::run).isInstanceOfSatisfying(BackofficeProblem.class,error -> assertThat(error.httpStatus()).isEqualTo(status)); }
}
