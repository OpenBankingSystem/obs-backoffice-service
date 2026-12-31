package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Service;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.onboarding.api.v1.*;

/** The trusted Onboarding workload authorizes RPCs; this adapter authorizes and audits the human employee. */
@Service
public class OnboardingGateway {
    private final BusinessGrpcClients clients;
    private final BusinessAudit audit;

    public OnboardingGateway(BusinessGrpcClients clients, BusinessAudit audit) {
        this.clients = clients;
        this.audit = audit;
    }

    public Onboarding begin(String companyId, BeginOnboardingRequest body, String key) {
        var request = request(companyId, body, key);
        return audit.execute("ONBOARDING_BEGIN", "company:" + request.getLegalEntityId(),
                () -> clients.invoke("onboarding", channel -> OnboardingServiceGrpc.newBlockingStub(channel).beginOnboarding(request)));
    }

    public Onboarding read(String onboardingId) {
        String id = CustomerRequestValidation.identifier(onboardingId);
        var request = GetOnboardingRequest.newBuilder().setOnboardingId(id).build();
        return audit.execute("ONBOARDING_READ", "onboarding:" + id,
                () -> clients.invoke("onboarding", channel -> OnboardingServiceGrpc.newBlockingStub(channel).getOnboarding(request)));
    }

    /** Resume uses the owner's existing durable workflow, including its original approved policy and per-step keys. */
    public Onboarding resume(String onboardingId) {
        String id = CustomerRequestValidation.identifier(onboardingId);
        var request = ResumeOnboardingRequest.newBuilder().setOnboardingId(id).build();
        return audit.execute("ONBOARDING_RESUME", "onboarding:" + id,
                () -> clients.invoke("onboarding", channel -> OnboardingServiceGrpc.newBlockingStub(channel).resumeOnboarding(request)));
    }

    public CompanyMigration beginMigration(BeginCompanyMigrationRequest body, String key) {
        var request = request(body, key);
        boolean existingCompany = !request.getLegalEntityId().isEmpty();
        // Source IDs, login identifiers, personal data and activation material never enter audit details.
        String resource = existingCompany ? "company:" + request.getLegalEntityId() : "company-migrations:new-company";
        return audit.execute("COMPANY_MIGRATION_BEGIN", resource,
                () -> clients.invoke("onboarding", channel -> OnboardingServiceGrpc.newBlockingStub(channel).beginCompanyMigration(request)));
    }

    public CompanyMigration readMigration(String migrationId) {
        String id = CustomerRequestValidation.identifier(migrationId);
        var request = GetCompanyMigrationRequest.newBuilder().setMigrationId(id).build();
        return audit.execute("COMPANY_MIGRATION_READ", "company-migration:" + id,
                () -> clients.invoke("onboarding", channel -> OnboardingServiceGrpc.newBlockingStub(channel).getCompanyMigration(request)));
    }

    /** Onboarding sends the secret to the phone of the approved snapshot; it never comes back here. */
    public String deliverActivation(String onboardingId, String key) {
        String id = CustomerRequestValidation.identifier(onboardingId);
        var request = DeliverActivationRequest.newBuilder().setOnboardingId(id).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        return audit.execute("ONBOARDING_ACTIVATION_DELIVER", "onboarding:" + id,
                () -> clients.invoke("onboarding", channel -> OnboardingServiceGrpc.newBlockingStub(channel).deliverActivation(request))).getMaskedPhone();
    }

    public static BeginOnboardingRequest request(String companyId, BeginOnboardingRequest body, String key) {
        String company = CustomerRequestValidation.identifier(companyId);
        CustomerRequestValidation.pathValue(body.getLegalEntityId(), company);
        requirePhone(body.getPersonal());
        var request = body.toBuilder().setLegalEntityId(company).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        if (request.getSerializedSize() > 60000) throw invalid();
        return request;
    }

    public static BeginCompanyMigrationRequest request(BeginCompanyMigrationRequest body, String key) {
        boolean existingCompany = !body.getLegalEntityId().isEmpty();
        if (existingCompany == body.hasCompanyDetails() || body.getEmployeesCount() < 1
                || body.getEmployeesCount() > 100) throw invalid();
        if (existingCompany) CustomerRequestValidation.identifier(body.getLegalEntityId());
        body.getEmployeesList().forEach(employee -> requirePhone(employee.getPersonal()));
        var request = body.toBuilder().setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        if (request.getSerializedSize() > 512000) throw invalid();
        return request;
    }

    /** Without a phone the customer could never receive the activation secret. */
    private static void requirePhone(ua.obs.userprofile.api.v1.PersonalData personal) {
        if (!personal.getPhoneNum().matches("\\+[1-9][0-9]{6,14}")) throw new BackofficeProblem(400, "PHONE_REQUIRED");
    }

    private static BackofficeProblem invalid() { return new BackofficeProblem(400, "INVALID_REQUEST"); }
}
