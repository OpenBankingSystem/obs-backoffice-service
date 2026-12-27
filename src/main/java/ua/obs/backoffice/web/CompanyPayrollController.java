package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.http.PayrollManagementGateway;
import ua.obs.backoffice.web.model.PayrollModels.*;

@RestController
@RequestMapping("/api/backoffice/v1/companies/{clientId}/payroll/projects")
public class CompanyPayrollController {
    private final PayrollManagementGateway payroll;
    public CompanyPayrollController(PayrollManagementGateway payroll) { this.payroll = payroll; }

    @GetMapping @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public List<RecordView<Project>> projects(@PathVariable UUID clientId, @RequestParam(defaultValue="100") @Min(1) @Max(500) int size, @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return payroll.projects(clientId,size,page);
    }
    @PostMapping @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Project> createProject(@PathVariable UUID clientId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Project request) {
        return payroll.createProject(clientId,key,request);
    }
    @GetMapping("/{projectId}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public RecordView<Project> project(@PathVariable UUID clientId, @PathVariable UUID projectId) { return payroll.project(clientId,projectId); }
    @PutMapping("/{projectId}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Project> updateProject(@PathVariable UUID clientId, @PathVariable UUID projectId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Edit<Project> request) {
        return payroll.updateProject(clientId,projectId,key,request);
    }
    @GetMapping("/{projectId}/employees") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public List<RecordView<Employee>> employees(@PathVariable UUID clientId, @PathVariable UUID projectId, @RequestParam(defaultValue="100") @Min(1) @Max(500) int size, @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return payroll.employees(clientId,projectId,size,page);
    }
    @PostMapping("/{projectId}/employees") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Employee> createEmployee(@PathVariable UUID clientId, @PathVariable UUID projectId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Employee request) {
        return payroll.createEmployee(clientId,projectId,key,request);
    }
    @GetMapping("/{projectId}/employees/{employeeId}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public RecordView<Employee> employee(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId) { return payroll.employee(clientId,projectId,employeeId); }
    @PutMapping("/{projectId}/employees/{employeeId}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Employee> updateEmployee(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Edit<Employee> request) {
        return payroll.updateEmployee(clientId,projectId,employeeId,key,request);
    }
    @PatchMapping("/{projectId}/employees/{employeeId}/compensation") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Employee> compensation(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Edit<Compensation> request) {
        return payroll.compensation(clientId,projectId,employeeId,key,request);
    }
    @GetMapping("/{projectId}/employees/{employeeId}/time-entries") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public List<RecordView<TimeEntry>> timeEntries(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(defaultValue="100") @Min(1) @Max(500) int size, @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) { return payroll.timeEntries(clientId,projectId,employeeId,from,to,size,page); }
    @PutMapping("/{projectId}/employees/{employeeId}/time-entries/{date}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<TimeEntry> updateTime(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @PathVariable LocalDate date,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Edit<TimeEntry> request) { return payroll.updateTime(clientId,projectId,employeeId,date,key,request); }
    @GetMapping("/{projectId}/employees/{employeeId}/reports") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public List<RecordView<MonthlyReport>> reports(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @RequestParam(defaultValue="100") @Min(1) @Max(500) int size, @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return payroll.reports(clientId,projectId,employeeId,size,page);
    }
    @GetMapping("/{projectId}/employees/{employeeId}/reports/{period}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public RecordView<MonthlyReport> report(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @PathVariable YearMonth period) { return payroll.report(clientId,projectId,employeeId,period); }
    @PutMapping("/{projectId}/employees/{employeeId}/reports/{period}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<MonthlyReport> updateReport(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID employeeId, @PathVariable YearMonth period,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Edit<MonthlyReport> request) { return payroll.updateReport(clientId,projectId,employeeId,period,key,request); }
    @PutMapping("/{projectId}/reports") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public List<RecordView<MonthlyReport>> batchReports(@PathVariable UUID clientId, @PathVariable UUID projectId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Reports request) {
        return payroll.batchReports(clientId,projectId,key,request);
    }
    @GetMapping("/{projectId}/runs") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public List<RecordView<Run>> runs(@PathVariable UUID clientId, @PathVariable UUID projectId, @RequestParam(defaultValue="100") @Min(1) @Max(500) int size, @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) { return payroll.runs(clientId,projectId,size,page); }
    @PostMapping("/{projectId}/runs") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Run> calculate(@PathVariable UUID clientId, @PathVariable UUID projectId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Calculate request) { return payroll.calculate(clientId,projectId,key,request); }
    @GetMapping("/{projectId}/runs/{runId}") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public RecordView<Run> run(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID runId) { return payroll.run(clientId,projectId,runId); }
    @PostMapping("/{projectId}/runs/{runId}/finalize") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.manage')")
    public RecordView<Run> finalizeRun(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID runId, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Finalize request) { return payroll.finalizeRun(clientId,projectId,runId,key,request); }
    @GetMapping("/{projectId}/runs/{runId}/payments") @PreAuthorize("@businessAuthorization.can(authentication, 'payroll.read')")
    public List<Payment> payments(@PathVariable UUID clientId, @PathVariable UUID projectId, @PathVariable UUID runId) { return payroll.payments(clientId,projectId,runId); }
}
