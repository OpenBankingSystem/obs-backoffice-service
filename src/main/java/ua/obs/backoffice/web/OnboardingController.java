package ua.obs.backoffice.web;

import org.springframework.http.HttpStatus;
import ua.obs.backoffice.web.response.ActivationDeliveryResponse;
import ua.obs.backoffice.web.response.ChangeRequestResponse;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.application.change.ChangeKind;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.OnboardingGateway;
import ua.obs.backoffice.web.mapper.OnboardingMapper;
import ua.obs.backoffice.web.request.CompanyMigrationBeginRequest;
import ua.obs.backoffice.web.request.OnboardingBeginRequest;
import ua.obs.backoffice.web.response.CompanyMigrationResponse;
import ua.obs.backoffice.web.response.OnboardingResponse;

/** Privileged reads expose workflow progress; activation material goes to the customer only. */
@RestController
@RequestMapping("/api/backoffice/v1")
public class OnboardingController {
    private final OnboardingGateway onboarding;
    private final ChangeRequests changes;
    public OnboardingController(OnboardingGateway onboarding, ChangeRequests changes) {
        this.onboarding = onboarding;
        this.changes = changes;
    }

    @PostMapping("/companies/{companyId}/onboarding")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ChangeRequestResponse begin(@PathVariable String companyId, @RequestHeader("Idempotency-Key") String key,
                                     @Valid @RequestBody OnboardingBeginRequest request) {
        return changes.submit(ChangeKind.ONBOARDING_BEGIN, companyId, null, request, key);
    }

    @GetMapping("/onboarding/{onboardingId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.read')")
    public OnboardingResponse read(@PathVariable String onboardingId) {
        return OnboardingMapper.toResponse(onboarding.read(onboardingId));
    }

    @PostMapping("/onboarding/{onboardingId}/resume")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    public OnboardingResponse resume(@PathVariable String onboardingId) {
        return OnboardingMapper.toResponse(onboarding.resume(onboardingId));
    }

    @PostMapping("/onboarding/{onboardingId}/activation-delivery")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    public ActivationDeliveryResponse deliverActivation(@PathVariable String onboardingId, @RequestHeader("Idempotency-Key") String key) {
        return new ActivationDeliveryResponse(onboarding.deliverActivation(onboardingId, key));
    }

    @PostMapping("/company-migrations")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ChangeRequestResponse beginMigration(@RequestHeader("Idempotency-Key") String key,
                                                   @Valid @RequestBody CompanyMigrationBeginRequest request) {
        String company = request.legalEntityId() == null || request.legalEntityId().isEmpty() ? null : request.legalEntityId();
        return changes.submit(ChangeKind.COMPANY_MIGRATION_BEGIN, company, null, request, key);
    }

    @GetMapping("/company-migrations/{migrationId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.read')")
    public CompanyMigrationResponse readMigration(@PathVariable String migrationId) {
        return OnboardingMapper.toResponse(onboarding.readMigration(migrationId));
    }
}
