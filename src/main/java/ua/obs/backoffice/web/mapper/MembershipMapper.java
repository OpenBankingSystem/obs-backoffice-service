package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.each;
import static ua.obs.backoffice.web.mapper.ProtoValues.enumValue;
import static ua.obs.backoffice.web.mapper.ProtoValues.instant;
import static ua.obs.backoffice.web.mapper.ProtoValues.set;
import static ua.obs.backoffice.web.mapper.ProtoValues.timestamp;

import ua.obs.access.api.v1.AccessMembership;
import ua.obs.access.api.v1.GrantMembershipRequest;
import ua.obs.access.api.v1.ListMembershipsResponse;
import ua.obs.access.api.v1.MembershipStatus;
import ua.obs.access.api.v1.PermissionEffect;
import ua.obs.access.api.v1.PermissionRule;
import ua.obs.access.api.v1.ReplaceMembershipRequest;
import ua.obs.backoffice.web.model.MembershipPolicy;
import ua.obs.backoffice.web.model.MemberVacation;
import ua.obs.backoffice.web.request.MembershipGrantRequest;
import ua.obs.backoffice.web.request.MembershipReplacementRequest;
import ua.obs.backoffice.web.response.MembershipPageResponse;
import ua.obs.backoffice.web.response.MembershipResponse;

/** Translates between the Backoffice membership API and Corporate Access's {@code access.proto}. */
public final class MembershipMapper {
    private MembershipMapper() {
    }

    public static GrantMembershipRequest toProto(MembershipGrantRequest request) {
        var proto = GrantMembershipRequest.newBuilder();
        set(request.userId(), proto::setUserId);
        set(request.policy(), policy -> proto.setPolicy(toProto(policy)));
        return proto.build();
    }

    public static ReplaceMembershipRequest toProto(MembershipReplacementRequest request) {
        var proto = ReplaceMembershipRequest.newBuilder();
        set(request.expectedRevision(), proto::setExpectedRevision);
        set(request.status(), status -> proto.setStatus(enumValue(MembershipStatus.class, status)));
        set(request.policy(), policy -> proto.setPolicy(toProto(policy)));
        return proto.build();
    }

    public static MembershipResponse toResponse(AccessMembership membership) {
        return new MembershipResponse(membership.getProfileId(), membership.getUserId(),
                membership.getLegalEntityId(), membership.getStatus().name(),
                membership.hasPolicy() ? toModel(membership.getPolicy()) : null, membership.getRevision(),
                instant(membership.hasCreatedAt(), membership.getCreatedAt()),
                instant(membership.hasUpdatedAt(), membership.getUpdatedAt()), membership.hasVacation()
                        ? new MemberVacation(instant(membership.getVacation().hasFrom(), membership.getVacation().getFrom()),
                                instant(membership.getVacation().hasUntil(), membership.getVacation().getUntil())) : null);
    }

    public static MembershipPageResponse toResponse(ListMembershipsResponse page) {
        return new MembershipPageResponse(
                page.getMembershipsList().stream().map(MembershipMapper::toResponse).toList(), page.getNextPageToken());
    }

    static ua.obs.access.api.v1.MembershipPolicy toProto(MembershipPolicy policy) {
        var proto = ua.obs.access.api.v1.MembershipPolicy.newBuilder();
        each(policy.roles(), proto::addRoles);
        each(policy.overrides(), rule -> proto.addOverrides(toProto(rule)));
        set(policy.validFrom(), from -> proto.setValidFrom(timestamp(from)));
        set(policy.validUntil(), until -> proto.setValidUntil(timestamp(until)));
        set(policy.positionDisplayName(), proto::setPositionDisplayName);
        return proto.build();
    }

    private static MembershipPolicy toModel(ua.obs.access.api.v1.MembershipPolicy policy) {
        return new MembershipPolicy(policy.getRolesList(),
                policy.getOverridesList().stream().map(MembershipMapper::toModel).toList(),
                instant(policy.hasValidFrom(), policy.getValidFrom()),
                instant(policy.hasValidUntil(), policy.getValidUntil()), policy.getPositionDisplayName());
    }

    private static PermissionRule toProto(MembershipPolicy.PermissionRule rule) {
        var proto = PermissionRule.newBuilder();
        set(rule.featureCode(), proto::setFeatureCode);
        set(rule.action(), proto::setAction);
        set(rule.effect(), effect -> proto.setEffect(enumValue(PermissionEffect.class, effect)));
        set(rule.resourceType(), proto::setResourceType);
        set(rule.resourceId(), proto::setResourceId);
        return proto.build();
    }

    private static MembershipPolicy.PermissionRule toModel(PermissionRule rule) {
        return new MembershipPolicy.PermissionRule(rule.getFeatureCode(), rule.getAction(), rule.getEffect().name(),
                rule.getResourceType(), rule.getResourceId());
    }
}
