package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.OrganizationInvitation;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationAuthorizationJpaEntity;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationInvitationJpaEntity;
import org.mapstruct.Mapper;

import java.util.EnumSet;
import java.util.Set;

// Invitations and authorization letters (#837).
@Mapper(componentModel = "spring")
public interface OrganizationAccessMapper {

    default OrganizationInvitationJpaEntity toJpaEntity(OrganizationInvitation d) {
        OrganizationInvitationJpaEntity e = new OrganizationInvitationJpaEntity();
        e.setInvitationId(d.getInvitationId());
        e.setOrganizationId(d.getOrganizationId());
        e.setEmail(d.getEmail());
        e.setCanTrade(d.getPermissions().contains(OrganizationPermission.TRADE));
        e.setCanAdminister(d.getPermissions().contains(OrganizationPermission.ADMINISTER));
        e.setStatus(d.getStatus());
        e.setInvitedByUserId(d.getInvitedByUserId());
        e.setCreatedAt(d.getCreatedAt());
        e.setExpiresAt(d.getExpiresAt());
        e.setDecidedAt(d.getDecidedAt());
        return e;
    }

    default OrganizationInvitation toDomain(OrganizationInvitationJpaEntity e) {
        return OrganizationInvitation.reconstitute(e.getInvitationId(), e.getOrganizationId(), e.getEmail(),
                permissions(e.isCanTrade(), false, e.isCanAdminister()), e.getInvitedByUserId(), e.getCreatedAt(),
                e.getExpiresAt(), e.getStatus(), e.getDecidedAt());
    }

    default OrganizationAuthorizationJpaEntity toJpaEntity(OrganizationAuthorization d) {
        OrganizationAuthorizationJpaEntity e = new OrganizationAuthorizationJpaEntity();
        e.setAuthorizationId(d.getAuthorizationId());
        e.setOrganizationId(d.getOrganizationId());
        e.setMemberUserId(d.getMemberUserId());
        e.setReviewId(d.getReviewId());
        e.setDocumentId(d.getDocumentId());
        e.setLetterNumber(d.getLetterNumber());
        e.setCanSign(d.getPermissions().contains(OrganizationPermission.SIGN));
        e.setCanAdminister(d.getPermissions().contains(OrganizationPermission.ADMINISTER));
        e.setStatus(d.getStatus());
        e.setExpiresAt(d.getExpiresAt());
        e.setSubmittedByUserId(d.getSubmittedByUserId());
        e.setSubmittedAt(d.getSubmittedAt());
        e.setRevokedAt(d.getRevokedAt());
        e.setRevokedBy(d.getRevokedBy());
        return e;
    }

    default OrganizationAuthorization toDomain(OrganizationAuthorizationJpaEntity e) {
        return OrganizationAuthorization.reconstitute(e.getAuthorizationId(), e.getOrganizationId(),
                e.getMemberUserId(), e.getReviewId(), e.getDocumentId(), e.getLetterNumber(),
                permissions(false, e.isCanSign(), e.isCanAdminister()), e.getStatus(), e.getExpiresAt(),
                e.getSubmittedByUserId(), e.getSubmittedAt(), e.getRevokedAt(), e.getRevokedBy());
    }

    private static Set<OrganizationPermission> permissions(boolean trade, boolean sign, boolean administer) {
        Set<OrganizationPermission> held = EnumSet.noneOf(OrganizationPermission.class);
        if (trade) {
            held.add(OrganizationPermission.TRADE);
        }
        if (sign) {
            held.add(OrganizationPermission.SIGN);
        }
        if (administer) {
            held.add(OrganizationPermission.ADMINISTER);
        }
        return held;
    }
}
