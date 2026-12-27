package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.MembershipManagementGateway;
import ua.obs.backoffice.web.mapper.MembershipMapper;
import ua.obs.backoffice.web.request.MembershipGrantRequest;
import ua.obs.backoffice.web.request.MembershipReplacementRequest;
import ua.obs.backoffice.web.response.MembershipPageResponse;
import ua.obs.backoffice.web.response.MembershipResponse;

@RestController
@RequestMapping("/api/backoffice/v1/companies/{clientId}/memberships")
public class CompanyMembershipController {
    private final MembershipManagementGateway memberships;

    public CompanyMembershipController(MembershipManagementGateway memberships) {
        this.memberships = memberships;
    }

    @GetMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.read')")
    public MembershipPageResponse list(@PathVariable String clientId, @RequestParam(defaultValue = "") String userId,
                                       @RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize, @RequestParam(defaultValue = "") String pageToken) {
        return MembershipMapper.toResponse(memberships.list(clientId, userId, pageSize, pageToken));
    }

    @GetMapping("/{profileId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.read')")
    public MembershipResponse get(@PathVariable String clientId, @PathVariable String profileId) {
        return MembershipMapper.toResponse(memberships.get(clientId, profileId));
    }

    @PostMapping
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.manage')")
    public MembershipResponse grant(@PathVariable String clientId, @RequestHeader("Idempotency-Key") String key,
                                    @RequestBody MembershipGrantRequest request) {
        return MembershipMapper.toResponse(memberships.grant(clientId, MembershipMapper.toProto(request), key));
    }

    @PutMapping("/{profileId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.manage')")
    public MembershipResponse replace(@PathVariable String clientId, @PathVariable String profileId,
                                      @RequestHeader("Idempotency-Key") String key, @RequestBody MembershipReplacementRequest request) {
        return MembershipMapper.toResponse(memberships.replace(clientId, profileId, MembershipMapper.toProto(request), key));
    }
}
