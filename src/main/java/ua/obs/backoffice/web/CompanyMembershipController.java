package ua.obs.backoffice.web;

import org.springframework.http.ResponseEntity;
import ua.obs.backoffice.web.response.ChangeRequestResponse;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.change.ChangeKind;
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
    private final ChangeRequests changes;

    public CompanyMembershipController(MembershipManagementGateway memberships, ChangeRequests changes) {
        this.memberships = memberships;
        this.changes = changes;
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
    public ResponseEntity<ChangeRequestResponse> grant(@PathVariable String clientId, @RequestHeader("Idempotency-Key") String key,
                                    @RequestBody MembershipGrantRequest request) {
        return ResponseEntity.accepted().body(changes.submit(ChangeKind.MEMBERSHIP_GRANT, clientId, null, request, key));
    }

    @PutMapping("/{profileId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'corporate.memberships.manage')")
    public ResponseEntity<Object> replace(@PathVariable String clientId, @PathVariable String profileId,
                                      @RequestHeader("Idempotency-Key") String key, @RequestBody MembershipReplacementRequest request) {
        var replacement = MembershipMapper.toProto(request);
        if (memberships.onlyWithdrawsAccess(clientId, profileId, replacement))
            return ResponseEntity.ok(MembershipMapper.toResponse(memberships.replace(clientId, profileId, replacement, key)));
        return ResponseEntity.accepted().body(changes.submit(ChangeKind.MEMBERSHIP_REPLACE, clientId, profileId, request, key));
    }
}
