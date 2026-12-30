package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationProfileChangeJpaEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OrganizationProfileChangeMapper {

    default OrganizationProfileChangeJpaEntity toJpaEntity(OrganizationProfileChange d) {
        OrganizationProfileChangeJpaEntity e = new OrganizationProfileChangeJpaEntity();
        e.setChangeId(d.changeId());
        e.setReviewId(d.reviewId());
        e.setOrganizationId(d.organizationId());
        e.setRequestedByUserId(d.requestedByUserId());
        e.setBankCode(d.bankCode());
        e.setBankAccountNumber(d.bankAccountNumber());
        e.setBankAccountHolderName(d.bankAccountHolderName());
        e.setRequestedAt(d.requestedAt());
        return e;
    }

    default OrganizationProfileChange toDomain(OrganizationProfileChangeJpaEntity e) {
        return new OrganizationProfileChange(e.getChangeId(), e.getReviewId(), e.getOrganizationId(),
                e.getRequestedByUserId(), e.getBankCode(), e.getBankAccountNumber(), e.getBankAccountHolderName(),
                e.getRequestedAt());
    }
}
