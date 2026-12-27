package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.each;
import static ua.obs.backoffice.web.mapper.ProtoValues.instant;
import static ua.obs.backoffice.web.mapper.ProtoValues.set;

import ua.obs.access.api.v1.AccessRole;
import ua.obs.access.api.v1.ListPermissionDefinitionsResponse;
import ua.obs.access.api.v1.ListRolesResponse;
import ua.obs.access.api.v1.RegisterRoleRequest;
import ua.obs.access.api.v1.ReplaceRoleRequest;
import ua.obs.access.api.v1.RolePermission;
import ua.obs.backoffice.web.model.CorporateRolePermission;
import ua.obs.backoffice.web.request.CorporateRoleCreateRequest;
import ua.obs.backoffice.web.request.CorporateRoleReplacementRequest;
import ua.obs.backoffice.web.response.CorporatePermissionDefinitionsResponse;
import ua.obs.backoffice.web.response.CorporateRolePageResponse;
import ua.obs.backoffice.web.response.CorporateRoleResponse;

/** Keeps company roles explicit at the Backoffice HTTP boundary. */
public final class CorporateRoleMapper {
    private CorporateRoleMapper() { }

    public static RegisterRoleRequest toProto(CorporateRoleCreateRequest request) {
        var proto = RegisterRoleRequest.newBuilder();
        set(request.name(), proto::setName);
        each(request.permissions(), permission -> proto.addPermissions(toProto(permission)));
        return proto.build();
    }

    public static ReplaceRoleRequest toProto(CorporateRoleReplacementRequest request) {
        var proto = ReplaceRoleRequest.newBuilder();
        set(request.expectedRevision(), proto::setExpectedRevision);
        each(request.permissions(), permission -> proto.addPermissions(toProto(permission)));
        return proto.build();
    }

    public static CorporateRoleResponse toResponse(AccessRole role) {
        return new CorporateRoleResponse(role.getLegalEntityId(), role.getName(),
                role.getPermissionsList().stream().map(CorporateRoleMapper::toModel).toList(), role.getRevision(),
                instant(role.hasCreatedAt(), role.getCreatedAt()), instant(role.hasUpdatedAt(), role.getUpdatedAt()));
    }

    public static CorporateRolePageResponse toResponse(ListRolesResponse page) {
        return new CorporateRolePageResponse(page.getRolesList().stream().map(CorporateRoleMapper::toResponse).toList(),
                page.getNextPageToken());
    }

    public static CorporatePermissionDefinitionsResponse toResponse(ListPermissionDefinitionsResponse catalogue) {
        return new CorporatePermissionDefinitionsResponse(
                catalogue.getPermissionsList().stream().map(CorporateRoleMapper::toModel).toList());
    }

    private static RolePermission toProto(CorporateRolePermission permission) {
        var proto = RolePermission.newBuilder();
        set(permission.featureCode(), proto::setFeatureCode);
        set(permission.action(), proto::setAction);
        return proto.build();
    }

    private static CorporateRolePermission toModel(RolePermission permission) {
        return new CorporateRolePermission(permission.getFeatureCode(), permission.getAction());
    }
}
