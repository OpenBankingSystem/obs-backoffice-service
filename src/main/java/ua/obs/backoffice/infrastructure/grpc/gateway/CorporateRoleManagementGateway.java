package ua.obs.backoffice.infrastructure.grpc.gateway;

import org.springframework.stereotype.Service;
import ua.obs.access.api.v1.AccessAdministrationServiceGrpc;
import ua.obs.access.api.v1.AccessRole;
import ua.obs.access.api.v1.GetRoleRequest;
import ua.obs.access.api.v1.ListPermissionDefinitionsRequest;
import ua.obs.access.api.v1.ListPermissionDefinitionsResponse;
import ua.obs.access.api.v1.ListRolesRequest;
import ua.obs.access.api.v1.ListRolesResponse;
import ua.obs.access.api.v1.RegisterRoleRequest;
import ua.obs.access.api.v1.ReplaceRoleRequest;
import ua.obs.backoffice.application.context.BusinessRequestContext;
import ua.obs.backoffice.application.service.BusinessAudit;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;

/** Corporate Access owns role definitions, supported permission pairs and concurrency receipts. */
@Service
public class CorporateRoleManagementGateway {
    private final BusinessGrpcClients clients;
    private final BusinessAudit audit;

    public CorporateRoleManagementGateway(BusinessGrpcClients clients, BusinessAudit audit) {
        this.clients = clients;
        this.audit = audit;
    }

    public ListPermissionDefinitionsResponse permissions() {
        return audit.execute("CORPORATE_PERMISSION_DEFINITIONS_READ", "corporate-permissions", () ->
                clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel)
                        .listPermissionDefinitions(ListPermissionDefinitionsRequest.getDefaultInstance())));
    }

    public ListRolesResponse list(String clientId, int pageSize, String pageToken) {
        String company = CustomerRequestValidation.identifier(clientId);
        if (pageSize < 1 || pageSize > 100 || pageToken == null) throw invalid();
        if (!pageToken.isEmpty()) roleName(pageToken);
        var request = ListRolesRequest.newBuilder().setLegalEntityId(company).setPageSize(pageSize)
                .setPageToken(pageToken).build();
        return audit.execute("CORPORATE_ROLES_LIST", "company:" + company, () -> {
            var page = clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).listRoles(request));
            for (var role : page.getRolesList()) requireScope(role, company, role.getName());
            return page;
        });
    }

    public AccessRole get(String clientId, String name) {
        String company = CustomerRequestValidation.identifier(clientId);
        String role = roleName(name);
        var request = GetRoleRequest.newBuilder().setLegalEntityId(company).setName(role).build();
        return audit.execute("CORPORATE_ROLE_READ", resource(company, role), () -> requireScope(
                clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).getRole(request)), company, role));
    }

    public AccessRole create(String clientId, RegisterRoleRequest body, String key) {
        var request = request(clientId, body, key);
        String company = request.getLegalEntityId(), role = request.getName();
        return audit.execute("CORPORATE_ROLE_CREATE", resource(company, role), () -> requireScope(
                clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).registerRole(request)), company, role));
    }

    public AccessRole replace(String clientId, String name, ReplaceRoleRequest body, String key) {
        var request = request(clientId, name, body, key);
        String company = request.getLegalEntityId(), role = request.getName();
        return audit.execute("CORPORATE_ROLE_REPLACE", resource(company, role), () -> requireScope(
                clients.invoke("access", channel -> AccessAdministrationServiceGrpc.newBlockingStub(channel).replaceRole(request)), company, role));
    }

    public static RegisterRoleRequest request(String clientId, RegisterRoleRequest body, String key) {
        String company = CustomerRequestValidation.identifier(clientId);
        if (body == null) throw invalid();
        CustomerRequestValidation.pathValue(body.getLegalEntityId(), company);
        roleName(body.getName());
        return body.toBuilder().setLegalEntityId(company).setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
    }

    public static ReplaceRoleRequest request(String clientId, String name, ReplaceRoleRequest body, String key) {
        String company = CustomerRequestValidation.identifier(clientId);
        String role = roleName(name);
        if (body == null || body.getExpectedRevision() < 1) throw invalid();
        CustomerRequestValidation.pathValue(body.getLegalEntityId(), company);
        CustomerRequestValidation.pathValue(body.getName(), role);
        return body.toBuilder().setLegalEntityId(company).setName(role)
                .setIdempotencyKey(BusinessRequestContext.idempotencyKey(key)).build();
    }

    private static String roleName(String value) {
        if (value == null || !value.matches("[A-Z][A-Z0-9_]{0,63}")) throw invalid();
        return value;
    }

    private static AccessRole requireScope(AccessRole result, String company, String name) {
        if (!result.getLegalEntityId().equals(company) || !result.getName().equals(name))
            throw new BackofficeProblem(503, "UPSTREAM_INVALID_RESPONSE");
        return result;
    }

    private static String resource(String company, String role) { return "company:" + company + " role:" + role; }
    private static BackofficeProblem invalid() { return new BackofficeProblem(400, "INVALID_REQUEST"); }
}
