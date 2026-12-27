package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Service;
import ua.obs.auth.api.v1.*;
import ua.obs.userprofile.api.v1.*;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

@Service
public class CustomerManagementGateway {
    private final BusinessGrpcClients clients;
    private final BusinessAudit audit;

    public CustomerManagementGateway(BusinessGrpcClients clients, BusinessAudit audit) {
        this.clients = clients;
        this.audit = audit;
    }

    public ListUsersResponse list(int size, String token, String search) {
        var request = ListUsersRequest.newBuilder().setPageSize(size).setPageToken(token).setSearch(search).build();
        return audit.execute("CUSTOMER_PROFILE_LIST", "customer-users",
                () -> clients.invoke("profiles", channel -> UserProfileServiceGrpc.newBlockingStub(channel).listUsers(request)));
    }

    public UserProfile get(String userId) {
        userId = CustomerRequestValidation.identifier(userId);
        var request = GetUserRequest.newBuilder().setUserId(userId).build();
        return audit.execute("CUSTOMER_PROFILE_READ", "customer-user:" + userId,
                () -> clients.invoke("profiles", channel -> UserProfileServiceGrpc.newBlockingStub(channel).getUser(request)));
    }

    // Explicit first step: Auth returns the stable customer UUID; retry with the same employee/key replays it.
    public ProvisionCustomerIdentityResponse provision(ProvisionCustomerIdentityRequest body, String key) {
        var request = body.toBuilder().setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        return audit.execute("CUSTOMER_IDENTITY_PROVISION", "customer-identities",
                () -> clients.invoke("identity", channel -> CustomerIdentityServiceGrpc.newBlockingStub(channel).provisionCustomerIdentity(request)));
    }

    // Explicit second step: this may be retried independently after partial onboarding; no cross-service atomicity is claimed.
    public UserProfile create(CreateUserRequest body, String key) {
        var request = body.toBuilder().setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        String user = CustomerRequestValidation.identifier(request.getUserId());
        return audit.execute("CUSTOMER_PROFILE_CREATE", "customer-user:" + user,
                () -> clients.invoke("profiles", channel -> UserProfileServiceGrpc.newBlockingStub(channel).createUser(request)));
    }

    public UserProfile update(String userId, UpdateUserRequest body, String key) {
        userId = CustomerRequestValidation.identifier(userId);
        var builder = body.toBuilder();
        CustomerRequestValidation.pathValue(builder.getUserId(), userId);
        var request = builder.setUserId(userId).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        return audit.execute("CUSTOMER_PROFILE_UPDATE", "customer-user:" + userId,
                () -> clients.invoke("profiles", channel -> UserProfileServiceGrpc.newBlockingStub(channel).updateUser(request)));
    }

    public UserSettingsView settings(String userId) {
        var request = GetUserRequest.newBuilder().setUserId(CustomerRequestValidation.identifier(userId)).build();
        return audit.execute("CUSTOMER_SETTINGS_READ", "customer-user:" + request.getUserId(),
                () -> clients.invoke("profiles", channel -> UserProfileServiceGrpc.newBlockingStub(channel).getSettings(request)));
    }

    public UserSettingsView patchSettings(String userId, UpdateSettingsRequest body, String key) {
        userId = CustomerRequestValidation.identifier(userId);
        if (body == null || !body.getUserId().isEmpty() || body.getExpectedVersion() < 1 || !body.hasSettings()
                || !body.hasUpdateMask()) throw new BackofficeProblem(400, "INVALID_SETTINGS_REQUEST");
        var paths = body.getUpdateMask().getPathsList();
        var fields = body.getSettings().getDescriptorForType();
        if (paths.isEmpty() || paths.size() > fields.getFields().size() || paths.stream().distinct().count() != paths.size()
                || paths.stream().anyMatch(path -> fields.findFieldByName(path) == null)
                || body.getSettings().getAllFields().keySet().stream().anyMatch(field -> !paths.contains(field.getName())))
            throw new BackofficeProblem(400, "INVALID_SETTINGS_REQUEST");
        if (body.getSettings().getTableSettingsJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 16 * 1024)
            throw new BackofficeProblem(400, "INVALID_SETTINGS_REQUEST");
        var request = body.toBuilder().setUserId(userId).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        return audit.execute("CUSTOMER_SETTINGS_UPDATE", "customer-user:" + userId,
                () -> clients.invoke("profiles", channel -> UserProfileServiceGrpc.newBlockingStub(channel).patchSettings(request)));
    }

    public CustomerIdentity identity(String userId) {
        var request = GetIdentityRequest.newBuilder().setUserId(CustomerRequestValidation.identifier(userId)).build();
        return audit.execute("CUSTOMER_IDENTITY_READ", "customer-user:" + request.getUserId(),
                () -> clients.invoke("identity", channel -> CustomerIdentityAdministrationServiceGrpc.newBlockingStub(channel).getIdentity(request)));
    }

    public CustomerIdentity identityStatus(String userId, SetIdentityStatusRequest body, String key) {
        userId = CustomerRequestValidation.identifier(userId);
        var builder = body.toBuilder();
        CustomerRequestValidation.pathValue(builder.getUserId(), userId);
        String actor = BusinessRequestContext.employeeId().toString();
        CustomerRequestValidation.pathValue(builder.getActorEmployeeId(), actor);
        var request = builder.setUserId(userId).setActorEmployeeId(actor)
                .setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
        return audit.execute("CUSTOMER_IDENTITY_STATUS", "customer-user:" + userId,
                () -> clients.invoke("identity", channel -> CustomerIdentityAdministrationServiceGrpc.newBlockingStub(channel).setIdentityStatus(request)));
    }
}
