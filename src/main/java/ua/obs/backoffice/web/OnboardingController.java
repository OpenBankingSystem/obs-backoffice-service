package ua.obs.backoffice.web;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.obs.backoffice.infrastructure.grpc.gateway.OnboardingGateway;
import ua.obs.backoffice.web.mapper.OnboardingMapper;
import ua.obs.backoffice.web.request.CompanyMigrationBeginRequest;
import ua.obs.backoffice.web.request.OnboardingBeginRequest;
import ua.obs.backoffice.web.response.CompanyMigrationResponse;
import ua.obs.backoffice.web.response.OnboardingResponse;

/** Privileged reads expose workflow progress; only administrative operations return activation material. */
@RestController
@RequestMapping("/api/backoffice/v1")
public class OnboardingController {
    private final OnboardingGateway onboarding;
    public OnboardingController(OnboardingGateway onboarding) { this.onboarding = onboarding; }

    @PostMapping("/companies/{companyId}/onboarding")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    public OnboardingResponse begin(@PathVariable String companyId, @RequestHeader("Idempotency-Key") String key,
                                     @Valid @RequestBody OnboardingBeginRequest request) {
        return OnboardingMapper.toResponse(onboarding.begin(companyId, OnboardingMapper.toProto(request), key), true);
    }

    @GetMapping("/onboarding/{onboardingId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.read')")
    public OnboardingResponse read(@PathVariable String onboardingId) {
        return OnboardingMapper.toResponse(onboarding.read(onboardingId), false);
    }

    @PostMapping("/onboarding/{onboardingId}/resume")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    public OnboardingResponse resume(@PathVariable String onboardingId) {
        return OnboardingMapper.toResponse(onboarding.resume(onboardingId), true);
    }

    @PostMapping("/company-migrations")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.manage')")
    public CompanyMigrationResponse beginMigration(@RequestHeader("Idempotency-Key") String key,
                                                   @Valid @RequestBody CompanyMigrationBeginRequest request) {
        return OnboardingMapper.toResponse(onboarding.beginMigration(OnboardingMapper.toProto(request), key), true);
    }

    @GetMapping("/company-migrations/{migrationId}")
    @PreAuthorize("@businessAuthorization.can(authentication, 'onboarding.read')")
    public CompanyMigrationResponse readMigration(@PathVariable String migrationId) {
        return OnboardingMapper.toResponse(onboarding.readMigration(migrationId), false);
    }
}
