package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.each;
import static ua.obs.backoffice.web.mapper.ProtoValues.instant;
import static ua.obs.backoffice.web.mapper.ProtoValues.set;

import ua.obs.backoffice.web.request.CompanyMigrationBeginRequest;
import ua.obs.backoffice.web.request.OnboardingBeginRequest;
import ua.obs.backoffice.web.response.CompanyMigrationResponse;
import ua.obs.backoffice.web.response.OnboardingResponse;
import ua.obs.onboarding.api.v1.BeginCompanyMigrationRequest;
import ua.obs.onboarding.api.v1.BeginOnboardingRequest;
import ua.obs.onboarding.api.v1.CompanyMigration;
import ua.obs.onboarding.api.v1.MigrationEmployee;
import ua.obs.onboarding.api.v1.Onboarding;

/** Explicit mappings preserve the approved snapshot and leave workflow execution and policy decisions to Onboarding. */
public final class OnboardingMapper {
    private OnboardingMapper() { }

    public static BeginOnboardingRequest toProto(OnboardingBeginRequest request) {
        var proto = BeginOnboardingRequest.newBuilder();
        set(request.legalEntityId(), proto::setLegalEntityId);
        set(request.loginIdentifier(), proto::setLoginIdentifier);
        set(request.sourceSystem(), proto::setSourceSystem);
        set(request.sourceSubjectId(), proto::setSourceSubjectId);
        set(request.personal(), personal -> proto.setPersonal(CustomerUserMapper.toProto(personal)));
        set(request.settings(), settings -> proto.setSettings(CustomerUserMapper.toProto(settings)));
        set(request.membershipPolicy(), policy -> proto.setMembershipPolicy(MembershipMapper.toProto(policy)));
        set(request.rulesVersion(), proto::setRulesVersion);
        each(request.legacyRoles(), proto::addLegacyRoles);
        each(request.legacyPermissions(), proto::addLegacyPermissions);
        return proto.build();
    }

    public static BeginCompanyMigrationRequest toProto(CompanyMigrationBeginRequest request) {
        var proto = BeginCompanyMigrationRequest.newBuilder();
        set(request.sourceSystem(), proto::setSourceSystem);
        set(request.legalEntityId(), proto::setLegalEntityId);
        set(request.companyDetails(), details -> proto.setCompanyDetails(CompanyMapper.toProto(details)));
        set(request.rulesVersion(), proto::setRulesVersion);
        each(request.employees(), employee -> proto.addEmployees(toProto(employee)));
        return proto.build();
    }

    public static OnboardingResponse toResponse(Onboarding workflow, boolean activationMaterial) {
        return new OnboardingResponse(workflow.getOnboardingId(), workflow.getUserId(), workflow.getProfileId(),
                workflow.getLegalEntityId(), workflow.getState().name(), workflow.getLastCompletedStep().name(),
                activationMaterial && !workflow.getActivationSecret().isEmpty() ? workflow.getActivationSecret() : null,
                instant(workflow.hasActivationExpiresAt(), workflow.getActivationExpiresAt()), workflow.getFailureReason(),
                instant(workflow.hasCreatedAt(), workflow.getCreatedAt()), instant(workflow.hasUpdatedAt(), workflow.getUpdatedAt()),
                workflow.getRulesVersion(), workflow.getMigrationClassification(), workflow.getPendingOperation(),
                workflow.getSourceSubjectId(), workflow.getMigrationId());
    }

    public static CompanyMigrationResponse toResponse(CompanyMigration migration, boolean activationMaterial) {
        return new CompanyMigrationResponse(migration.getMigrationId(), migration.getLegalEntityId(),
                migration.getState().name(), migration.getEmployeesList().stream()
                        .map(employee -> toResponse(employee, activationMaterial)).toList(),
                migration.getFailureReason(), migration.getRulesVersion(),
                instant(migration.hasCreatedAt(), migration.getCreatedAt()), instant(migration.hasUpdatedAt(), migration.getUpdatedAt()));
    }

    private static MigrationEmployee toProto(CompanyMigrationBeginRequest.Employee employee) {
        var proto = MigrationEmployee.newBuilder();
        set(employee.sourceSubjectId(), proto::setSourceSubjectId);
        set(employee.loginIdentifier(), proto::setLoginIdentifier);
        set(employee.personal(), personal -> proto.setPersonal(CustomerUserMapper.toProto(personal)));
        set(employee.settings(), settings -> proto.setSettings(CustomerUserMapper.toProto(settings)));
        each(employee.legacyRoles(), proto::addLegacyRoles);
        each(employee.legacyPermissions(), proto::addLegacyPermissions);
        return proto.build();
    }
}
