package ua.obs.backoffice.infrastructure.http;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.web.model.PayrollModels.*;

/** Calls Payroll's company-scoped internal API; no calculation or foreign database access lives here. */
@Component
public class PayrollManagementGateway {
    private static final TypeReference<RecordView<Project>> PROJECT = new TypeReference<>() { };
    private static final TypeReference<List<RecordView<Project>>> PROJECTS = new TypeReference<>() { };
    private static final TypeReference<RecordView<Employee>> EMPLOYEE = new TypeReference<>() { };
    private static final TypeReference<List<RecordView<Employee>>> EMPLOYEES = new TypeReference<>() { };
    private static final TypeReference<RecordView<TimeEntry>> TIME = new TypeReference<>() { };
    private static final TypeReference<List<RecordView<TimeEntry>>> TIMES = new TypeReference<>() { };
    private static final TypeReference<RecordView<MonthlyReport>> REPORT = new TypeReference<>() { };
    private static final TypeReference<List<RecordView<MonthlyReport>>> REPORTS = new TypeReference<>() { };
    private static final TypeReference<RecordView<Run>> RUN = new TypeReference<>() { };
    private static final TypeReference<List<RecordView<Run>>> RUNS = new TypeReference<>() { };
    private static final TypeReference<List<Payment>> PAYMENTS = new TypeReference<>() { };
    private final BusinessHttpClients clients;
    private final BusinessAudit audit;

    public PayrollManagementGateway(BusinessHttpClients clients, BusinessAudit audit) { this.clients = clients; this.audit = audit; }

    public List<RecordView<Project>> projects(UUID client, int size, int page) {
        return list("PAYROLL_PROJECTS_READ", client, null, null, "PROJECT", paging(size,page), PROJECTS);
    }
    public RecordView<Project> project(UUID client, UUID project) {
        return read("PAYROLL_PROJECT_READ", client, id(project), null, project, "PROJECT", "/" + project, PROJECT);
    }
    public RecordView<Project> createProject(UUID client, String key, Project request) {
        required(request);
        return write("PAYROLL_PROJECT_CREATE", client, null, null, null, "PROJECT", "POST", "", key, request, PROJECT);
    }
    public RecordView<Project> updateProject(UUID client, UUID project, String key, Edit<Project> request) {
        edit(request,1);
        return write("PAYROLL_PROJECT_UPDATE", client, id(project), null, project, "PROJECT", "PUT", "/" + project, key, request, PROJECT);
    }
    public List<RecordView<Employee>> employees(UUID client, UUID project, int size, int page) {
        return list("PAYROLL_EMPLOYEES_READ", client, id(project), null, "EMPLOYEE", "/" + project + "/employees" + paging(size,page), EMPLOYEES);
    }
    public RecordView<Employee> employee(UUID client, UUID project, UUID employee) {
        return read("PAYROLL_EMPLOYEE_READ", client, id(project), id(employee), employee, "EMPLOYEE", employeePath(project,employee), EMPLOYEE);
    }
    public RecordView<Employee> createEmployee(UUID client, UUID project, String key, Employee request) {
        required(request);
        return write("PAYROLL_EMPLOYEE_CREATE", client, id(project), null, null, "EMPLOYEE", "POST", "/" + project + "/employees", key, request, EMPLOYEE);
    }
    public RecordView<Employee> updateEmployee(UUID client, UUID project, UUID employee, String key, Edit<Employee> request) {
        edit(request,1);
        return write("PAYROLL_EMPLOYEE_UPDATE", client, id(project), id(employee), employee, "EMPLOYEE", "PUT", employeePath(project,employee), key, request, EMPLOYEE);
    }
    public RecordView<Employee> compensation(UUID client, UUID project, UUID employee, String key, Edit<Compensation> request) {
        edit(request,1);
        return write("PAYROLL_COMPENSATION_UPDATE", client, id(project), id(employee), employee, "EMPLOYEE", "PATCH", employeePath(project,employee) + "/compensation", key, request, EMPLOYEE);
    }
    public List<RecordView<TimeEntry>> timeEntries(UUID client, UUID project, UUID employee, LocalDate from, LocalDate to, int size, int page) {
        if (from == null || to == null || from.isAfter(to)) throw invalid();
        return list("PAYROLL_TIME_READ", client, id(project), id(employee), "TIME_ENTRY", employeePath(project,employee) + "/time-entries"
                + paging(size,page) + "&from=" + from + "&to=" + to, TIMES);
    }
    public RecordView<TimeEntry> updateTime(UUID client, UUID project, UUID employee, LocalDate date, String key, Edit<TimeEntry> request) {
        edit(request,0);
        if (date == null || !date.equals(request.details().date())) throw invalid();
        return write("PAYROLL_TIME_UPDATE", client, id(project), id(employee), null, "TIME_ENTRY", "PUT", employeePath(project,employee)
                + "/time-entries/" + date, key, request, TIME);
    }
    public List<RecordView<MonthlyReport>> reports(UUID client, UUID project, UUID employee, int size, int page) {
        return list("PAYROLL_REPORTS_READ", client, id(project), id(employee), "MONTH_REPORT", employeePath(project,employee) + "/reports" + paging(size,page), REPORTS);
    }
    public RecordView<MonthlyReport> report(UUID client, UUID project, UUID employee, YearMonth period) {
        required(period);
        return read("PAYROLL_REPORT_READ", client, id(project), id(employee), null, "MONTH_REPORT", employeePath(project,employee) + "/reports/" + period, REPORT);
    }
    public RecordView<MonthlyReport> updateReport(UUID client, UUID project, UUID employee, YearMonth period, String key, Edit<MonthlyReport> request) {
        edit(request,0);
        if (period == null || !period.equals(request.details().period())) throw invalid();
        return write("PAYROLL_REPORT_UPDATE", client, id(project), id(employee), null, "MONTH_REPORT", "PUT", employeePath(project,employee)
                + "/reports/" + period, key, request, REPORT);
    }
    public List<RecordView<MonthlyReport>> batchReports(UUID client, UUID project, String key, Reports request) {
        required(request); id(project);
        if (request.reports() == null || request.reports().isEmpty() || request.reports().size() > 500
                || request.reports().stream().anyMatch(item -> item == null || item.employeeId() == null
                    || item.expectedRevision() == null || item.expectedRevision() < 0 || item.details() == null)
                || request.reports().stream().map(ReportItem::employeeId).distinct().count() != request.reports().size()) throw invalid();
        request.reports().forEach(item -> id(item.employeeId()));
        return audit.execute("PAYROLL_REPORTS_UPDATE", resource(client,project,null), () -> {
            var result = clients.write("payroll", "PUT", path(client) + "/" + project + "/reports", key, request, REPORTS);
            if (result == null || result.size() != request.reports().size()) throw upstream();
            var employeeIds = request.reports().stream().map(ReportItem::employeeId).collect(java.util.stream.Collectors.toSet());
            for (var item : result) {
                check(item,project,null,null,"MONTH_REPORT");
                if (!employeeIds.remove(item.employeeId())) throw upstream();
            }
            return result;
        });
    }
    public List<RecordView<Run>> runs(UUID client, UUID project, int size, int page) {
        return list("PAYROLL_RUNS_READ", client, id(project), null, "RUN", "/" + project + "/runs" + paging(size,page), RUNS);
    }
    public RecordView<Run> run(UUID client, UUID project, UUID run) {
        return read("PAYROLL_RUN_READ", client, id(project), null, id(run), "RUN", "/" + project + "/runs/" + run, RUN);
    }
    public RecordView<Run> calculate(UUID client, UUID project, String key, Calculate request) {
        required(request);
        if (request.period() == null || request.paymentDate() == null || request.paymentDate().isBefore(request.period().atDay(1))
                || request.employeeIds() != null && (request.employeeIds().size() > 500
                    || request.employeeIds().stream().distinct().count() != request.employeeIds().size())) throw invalid();
        if (request.employeeIds() != null) request.employeeIds().forEach(PayrollManagementGateway::id);
        return write("PAYROLL_RUN_CALCULATE", client, id(project), null, null, "RUN", "POST", "/" + project + "/runs", key, request, RUN);
    }
    public RecordView<Run> finalizeRun(UUID client, UUID project, UUID run, String key, Finalize request) {
        required(request);
        if (request.expectedRevision() == null || request.expectedRevision() < 1) throw invalid();
        return write("PAYROLL_RUN_FINALIZE", client, id(project), null, id(run), "RUN", "POST", "/" + project + "/runs/" + run + "/finalize", key, request, RUN);
    }
    public List<Payment> payments(UUID client, UUID project, UUID run) {
        id(project); id(run);
        return audit.execute("PAYROLL_PAYMENTS_READ", resource(client,project,run), () -> {
            var result = clients.get("payroll", path(client) + "/" + project + "/runs/" + run + "/payments", PAYMENTS);
            if (result == null || result.stream().anyMatch(payment -> payment == null || !run.equals(payment.runId()))) throw upstream();
            return result;
        });
    }

    private <T> RecordView<T> read(String action, UUID client, UUID project, UUID employee, UUID record, String kind,
            String suffix, TypeReference<RecordView<T>> type) {
        return audit.execute(action,resource(client,project,record), () -> check(clients.get("payroll", path(client) + suffix,type),project,employee,record,kind));
    }
    private <T> List<RecordView<T>> list(String action, UUID client, UUID project, UUID employee, String kind,
            String suffix, TypeReference<List<RecordView<T>>> type) {
        return audit.execute(action,resource(client,project,employee), () -> {
            var result = clients.get("payroll",path(client) + suffix,type);
            if (result == null) throw upstream();
            result.forEach(item -> check(item,project,employee,null,kind));
            return result;
        });
    }
    private <T> RecordView<T> write(String action, UUID client, UUID project, UUID employee, UUID record, String kind,
            String method, String suffix, String key, Object body, TypeReference<RecordView<T>> type) {
        return audit.execute(action,resource(client,project,record), () -> check(clients.write("payroll",method,path(client) + suffix,key,body,type),project,employee,record,kind));
    }
    private static <T> RecordView<T> check(RecordView<T> result, UUID project, UUID employee, UUID record, String kind) {
        if (result == null || result.id() == null || result.details() == null || result.revision() < 1
                || !kind.equals(result.kind()) || project != null && !project.equals(result.projectId())
                || employee != null && !employee.equals(result.employeeId()) || record != null && !record.equals(result.id())
                || "PROJECT".equals(kind) && !result.id().equals(result.projectId())) throw upstream();
        return result;
    }
    private static String path(UUID client) { return "/internal/v1/clients/" + id(client) + "/payroll/projects"; }
    private static String employeePath(UUID project, UUID employee) { return "/" + id(project) + "/employees/" + id(employee); }
    private static UUID id(UUID value) {
        if (value == null || value.version() != 7 || value.variant() != 2) throw invalid();
        return value;
    }
    private static String resource(UUID client, UUID project, UUID record) {
        id(client); return "company:" + client + (project == null ? "" : " project:" + project) + (record == null ? "" : " record:" + record);
    }
    private static String paging(int size, int page) {
        if (size < 1 || size > 500 || page < 0 || page > 1000000) throw invalid();
        return "?size=" + size + "&page=" + page;
    }
    private static void edit(Edit<?> request, long minimumRevision) {
        if (request == null || request.expectedRevision() == null || request.expectedRevision() < minimumRevision || request.details() == null) throw invalid();
    }
    private static void required(Object request) { if (request == null) throw invalid(); }
    private static BackofficeProblem invalid() { return new BackofficeProblem(400,"INVALID_PAYROLL_REQUEST"); }
    private static BackofficeProblem upstream() { return new BackofficeProblem(503,"INVALID_UPSTREAM_RESPONSE"); }
}
