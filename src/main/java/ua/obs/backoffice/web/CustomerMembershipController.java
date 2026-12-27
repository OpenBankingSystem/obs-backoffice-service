package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.MembershipManagementGateway;
import ua.obs.backoffice.web.mapper.MembershipMapper;
import ua.obs.backoffice.web.response.MembershipPageResponse;

@RestController
@RequestMapping("/api/backoffice/v1/customer-users/{userId}/memberships")
public class CustomerMembershipController {
    private final MembershipManagementGateway memberships;

    public CustomerMembershipController(MembershipManagementGateway memberships) {
        this.memberships = memberships;
    }

    @GetMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.read')")
    public MembershipPageResponse list(@PathVariable String userId, @RequestParam(defaultValue = "") String clientId,
                                       @RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize, @RequestParam(defaultValue = "") String pageToken) {
        return MembershipMapper.toResponse(memberships.list(clientId, userId, pageSize, pageToken));
    }
}
