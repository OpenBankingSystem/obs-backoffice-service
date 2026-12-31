package ua.obs.backoffice.web;

import ua.obs.backoffice.web.response.ChangeRequestResponse;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.change.ChangeKind;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.CorporateRoleManagementGateway;
import ua.obs.backoffice.web.mapper.CorporateRoleMapper;
import ua.obs.backoffice.web.request.CorporateRoleCreateRequest;
import ua.obs.backoffice.web.request.CorporateRoleReplacementRequest;
import ua.obs.backoffice.web.response.CorporatePermissionDefinitionsResponse;
import ua.obs.backoffice.web.response.CorporateRolePageResponse;
import ua.obs.backoffice.web.response.CorporateRoleResponse;

@RestController
@RequestMapping("/api/backoffice/v1")
public class CorporateRoleController {
    private final CorporateRoleManagementGateway roles;
    private final ChangeRequests changes;

    public CorporateRoleController(CorporateRoleManagementGateway roles, ChangeRequests changes) {
        this.roles = roles;
        this.changes = changes;
    }

    @GetMapping("/corporate-permissions")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.roles.read')")
    public CorporatePermissionDefinitionsResponse permissions() {
        return CorporateRoleMapper.toResponse(roles.permissions());
    }

    @GetMapping("/companies/{clientId}/roles")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.roles.read')")
    public CorporateRolePageResponse list(@PathVariable String clientId, @RequestParam(defaultValue = "50") int pageSize,
            @RequestParam(defaultValue = "") String pageToken) {
        return CorporateRoleMapper.toResponse(roles.list(clientId, pageSize, pageToken));
    }

    @GetMapping("/companies/{clientId}/roles/{name}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.roles.read')")
    public CorporateRoleResponse get(@PathVariable String clientId, @PathVariable String name) {
        return CorporateRoleMapper.toResponse(roles.get(clientId, name));
    }

    @PostMapping("/companies/{clientId}/roles")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.roles.manage')")
    public ChangeRequestResponse create(@PathVariable String clientId, @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody CorporateRoleCreateRequest request) {
        return changes.submit(ChangeKind.ROLE_CREATE, clientId, request.name(), request, key);
    }

    @PutMapping("/companies/{clientId}/roles/{name}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.roles.manage')")
    public ChangeRequestResponse replace(@PathVariable String clientId, @PathVariable String name,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody CorporateRoleReplacementRequest request) {
        return changes.submit(ChangeKind.ROLE_REPLACE, clientId, name, request, key);
    }
}
