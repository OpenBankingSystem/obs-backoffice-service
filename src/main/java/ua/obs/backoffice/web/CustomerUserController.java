package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.CustomerManagementGateway;
import ua.obs.backoffice.web.mapper.CustomerUserMapper;
import ua.obs.backoffice.web.request.CustomerIdentityProvisionRequest;
import ua.obs.backoffice.web.request.CustomerUserCreateRequest;
import ua.obs.backoffice.web.request.CustomerUserUpdateRequest;
import ua.obs.backoffice.web.request.IdentityStatusChangeRequest;
import ua.obs.backoffice.web.response.CustomerIdentityProvisionResponse;
import ua.obs.backoffice.web.response.CustomerIdentityResponse;
import ua.obs.backoffice.web.response.CustomerUserPageResponse;
import ua.obs.backoffice.web.response.CustomerUserResponse;

@RestController
@RequestMapping("/api/backoffice/v1/customer-users")
public class CustomerUserController {
    private final CustomerManagementGateway customers;

    public CustomerUserController(CustomerManagementGateway customers) {
        this.customers = customers;
    }

    @GetMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.read')")
    public CustomerUserPageResponse list(@RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize,
                                         @RequestParam(defaultValue = "") String pageToken, @RequestParam(defaultValue = "") String search) {
        return CustomerUserMapper.toResponse(customers.list(pageSize, pageToken, search));
    }

    @GetMapping("/{userId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.read')")
    public CustomerUserResponse get(@PathVariable String userId) {
        return CustomerUserMapper.toResponse(customers.get(userId));
    }

    @PostMapping("/identities")
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.manage')")
    public CustomerIdentityProvisionResponse provision(@RequestHeader("Idempotency-Key") String key,
                                                       @RequestBody CustomerIdentityProvisionRequest request) {
        return CustomerUserMapper.toResponse(customers.provision(CustomerUserMapper.toProto(request), key));
    }

    @PostMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.manage')")
    public CustomerUserResponse create(@RequestHeader("Idempotency-Key") String key, @RequestBody CustomerUserCreateRequest request) {
        return CustomerUserMapper.toResponse(customers.create(CustomerUserMapper.toProto(request), key));
    }

    @PatchMapping("/{userId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.manage')")
    public CustomerUserResponse update(@PathVariable String userId, @RequestHeader("Idempotency-Key") String key,
                                       @RequestBody CustomerUserUpdateRequest request) {
        return CustomerUserMapper.toResponse(customers.update(userId, CustomerUserMapper.toProto(request), key));
    }

    @GetMapping("/{userId}/identity-status")
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.read')")
    public CustomerIdentityResponse identity(@PathVariable String userId) {
        return CustomerUserMapper.toResponse(customers.identity(userId));
    }

    @PutMapping("/{userId}/identity-status")
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.manage')")
    public CustomerIdentityResponse status(@PathVariable String userId, @RequestHeader("Idempotency-Key") String key,
                                           @RequestBody IdentityStatusChangeRequest request) {
        return CustomerUserMapper.toResponse(customers.identityStatus(userId, CustomerUserMapper.toProto(request), key));
    }
}
