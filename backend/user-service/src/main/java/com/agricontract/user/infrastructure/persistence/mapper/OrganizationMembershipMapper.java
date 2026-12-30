package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationMembershipJpaEntity;
import org.mapstruct.Mapper;

import java.util.EnumSet;
import java.util.Set;

@Mapper(componentModel = "spring")
public interface OrganizationMembershipMapper {

    default OrganizationMembershipJpaEntity toJpaEntity(OrganizationMembership d) {
        OrganizationMembershipJpaEntity e = new OrganizationMembershipJpaEntity();
        e.setUserId(d.getUserId());
        e.setOrganizationId(d.getOrganizationId());
        e.setJoinedAt(d.getJoinedAt());
        copyState(d, e);
        return e;
    }

    /** Every field an update may change: a change of representative moves the root position and its permissions. */
    default void copyState(OrganizationMembership d, OrganizationMembershipJpaEntity e) {
        e.setLegalRepresentative(d.isLegalRepresentative());
        Set<OrganizationPermission> permissions = d.getPermissions();
        e.setCanTrade(permissions.contains(OrganizationPermission.TRADE));
        e.setCanSign(permissions.contains(OrganizationPermission.SIGN));
        e.setCanAdminister(permissions.contains(OrganizationPermission.ADMINISTER));
        e.setAuthorizationExpiresAt(d.getAuthorizationExpiresAt());
        e.setAdministerExpiresAt(d.getAdministerExpiresAt());
        e.setStatus(d.getStatus());
        e.setSuspendedAt(d.getSuspendedAt());
        e.setSuspensionReason(d.getSuspensionReason());
        e.setSuspensionReviewId(d.getSuspensionReviewId());
        e.setSuspensionReviewKind(d.getSuspensionReviewKind());
    }

    default OrganizationMembership toDomain(OrganizationMembershipJpaEntity e) {
        Set<OrganizationPermission> permissions = EnumSet.noneOf(OrganizationPermission.class);
        if (e.isCanTrade()) {
            permissions.add(OrganizationPermission.TRADE);
        }
        if (e.isCanSign()) {
            permissions.add(OrganizationPermission.SIGN);
        }
        if (e.isCanAdminister()) {
            permissions.add(OrganizationPermission.ADMINISTER);
        }
        return OrganizationMembership.reconstitute(e.getOrganizationId(), e.getUserId(), e.isLegalRepresentative(),
                permissions, e.getAuthorizationExpiresAt(), e.getAdministerExpiresAt(), e.getJoinedAt(), e.getStatus(),
                e.getSuspendedAt(),
                e.getSuspensionReason(), e.getSuspensionReviewId(), e.getSuspensionReviewKind());
    }
}
