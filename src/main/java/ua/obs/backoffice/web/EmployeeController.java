package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.service.EmployeePermissionAssignment;
import ua.obs.backoffice.application.service.EmployeeProfiles;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.web.response.EmployeePermissionResponse;
import ua.obs.backoffice.web.response.EmployeeResponse;
import ua.obs.backoffice.web.response.MeResponse;
import ua.obs.backoffice.web.response.PageResponse;

@RestController
@RequestMapping(value = "/api/backoffice/v1", produces = MediaType.APPLICATION_JSON_VALUE)
public class EmployeeController {
    private final EmployeeProfiles profiles;
    private final EmployeePermissionAssignment assignments;

    public EmployeeController(EmployeeProfiles profiles, EmployeePermissionAssignment assignments) {
        this.profiles = profiles;
        this.assignments = assignments;
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public MeResponse me(@AuthenticationPrincipal BackofficePrincipal principal) {
        var profile = profiles.observe(actor(principal));
        var grants = assignments.effectiveForEmployee(principal.employeeId()).stream()
                .map(EmployeePermissionResponse::from).toList();
        return new MeResponse(EmployeeResponse.from(profile), principal.mfaVerifiedAt(), grants);
    }

    @GetMapping("/employees")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN', 'SECURITY', 'REGULATOR')")
    public PageResponse<EmployeeResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                               @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(profiles.search(PageRequest.of(page, size)), EmployeeResponse::from);
    }

    @GetMapping("/employees/{employeeId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN', 'SECURITY', 'REGULATOR') or #employeeId == principal.employeeId()")
    public EmployeeResponse get(@PathVariable UUID employeeId) {
        return EmployeeResponse.from(profiles.get(employeeId));
    }

    @GetMapping("/employees/{employeeId}/permissions")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN', 'SECURITY', 'REGULATOR') or #employeeId == principal.employeeId()")
    public List<EmployeePermissionResponse> permissions(@PathVariable UUID employeeId) {
        return assignments.listForEmployee(employeeId).stream().map(EmployeePermissionResponse::from).toList();
    }

    @PutMapping("/employees/{employeeId}/permissions/{code}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void grant(@PathVariable UUID employeeId, @PathVariable String code,
                      @AuthenticationPrincipal BackofficePrincipal principal) {
        assignments.grant(employeeId, code, actor(principal));
    }

    @DeleteMapping("/employees/{employeeId}/permissions/{code}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID employeeId, @PathVariable String code,
                       @AuthenticationPrincipal BackofficePrincipal principal) {
        assignments.revoke(employeeId, code, actor(principal));
    }

    private static EmployeeIdentity actor(BackofficePrincipal principal) {
        return new EmployeeIdentity(principal.employeeId(), principal.email(), principal.displayName(), principal.roles(), true);
    }
}
