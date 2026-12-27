package ua.obs.backoffice.web;

import jakarta.validation.Valid;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.service.PermissionCatalog;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
import ua.obs.backoffice.infrastructure.security.BackofficePrincipal;
import ua.obs.backoffice.web.request.PermissionRequest;
import ua.obs.backoffice.web.response.PermissionResponse;
import ua.obs.backoffice.web.request.PermissionUpdateRequest;

@RestController
@RequestMapping(value = "/api/backoffice/v1/permissions", produces = MediaType.APPLICATION_JSON_VALUE)
public class PermissionController {
    private final PermissionCatalog catalog;

    public PermissionController(PermissionCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN', 'SECURITY', 'REGULATOR')")
    public List<PermissionResponse> list() {
        return catalog.list().stream().map(PermissionResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public PermissionResponse create(@Valid @RequestBody PermissionRequest request,
                                     @AuthenticationPrincipal BackofficePrincipal principal) {
        return PermissionResponse.from(catalog.create(request.code(), request.audience(), request.description(), actor(principal)));
    }

    @PatchMapping(value = "/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PermissionResponse update(@PathVariable String code, @Valid @RequestBody PermissionUpdateRequest request,
                                     @AuthenticationPrincipal BackofficePrincipal principal) {
        return PermissionResponse.from(catalog.update(code, request.audience(), request.description(), actor(principal)));
    }

    @DeleteMapping("/{code}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String code, @AuthenticationPrincipal BackofficePrincipal principal) {
        catalog.delete(code, actor(principal));
    }

    private static EmployeeIdentity actor(BackofficePrincipal principal) {
        return new EmployeeIdentity(principal.employeeId(), principal.email(), principal.displayName(), principal.roles(), true);
    }
}
