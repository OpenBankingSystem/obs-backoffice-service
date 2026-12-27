package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.CustomerManagementGateway;
import ua.obs.backoffice.web.mapper.CustomerUserMapper;
import ua.obs.backoffice.web.request.CustomerUserSettingsRequest;
import ua.obs.backoffice.web.response.CustomerUserSettingsResponse;

@RestController
@RequestMapping("/api/backoffice/v1/customer-users/{userId}/settings")
public class CustomerUserSettingsController {
    private final CustomerManagementGateway customers;
    public CustomerUserSettingsController(CustomerManagementGateway customers) { this.customers = customers; }

    @GetMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.read')")
    public CustomerUserSettingsResponse get(@PathVariable String userId) {
        return CustomerUserMapper.toResponse(customers.settings(userId));
    }

    @PatchMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'customers.users.manage')")
    public CustomerUserSettingsResponse patch(@PathVariable String userId, @RequestHeader("Idempotency-Key") String key,
                                              @Valid @RequestBody CustomerUserSettingsRequest request) {
        return CustomerUserMapper.toResponse(customers.patchSettings(userId, CustomerUserMapper.toProto(request), key));
    }
}
