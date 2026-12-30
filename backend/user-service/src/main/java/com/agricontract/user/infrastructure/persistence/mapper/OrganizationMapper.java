package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationJpaEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OrganizationMapper {

    default OrganizationJpaEntity toJpaEntity(Organization domain) {
        OrganizationJpaEntity entity = new OrganizationJpaEntity();
        entity.setOrganizationId(domain.getOrganizationId());
        entity.setTaxCode(domain.getTaxCode());
        entity.setType(domain.getType());
        entity.setTradingRole(domain.getTradingRole());
        entity.setLegalName(domain.getLegalName());
        entity.setAddress(domain.getAddress());
        entity.setStatus(domain.getStatus());
        entity.setLegalRepresentativeName(domain.getLegalRepresentativeName());
        entity.setLegalRepresentativeContact(domain.getLegalRepresentativeContact());
        entity.setLegalRepresentativeUserId(domain.getLegalRepresentativeUserId());
        entity.setBankCode(domain.getBankCode());
        entity.setBankAccountNumber(domain.getBankAccountNumber());
        entity.setBankAccountHolderName(domain.getBankAccountHolderName());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setVerifiedAt(domain.getVerifiedAt());
        return entity;
    }

    default Organization toDomain(OrganizationJpaEntity e) {
        return Organization.reconstitute(e.getOrganizationId(), e.getTaxCode(), e.getType(), e.getTradingRole(),
                e.getLegalName(), e.getAddress(), e.getStatus(), e.getLegalRepresentativeName(),
                e.getLegalRepresentativeContact(), e.getLegalRepresentativeUserId(), e.getBankCode(),
                e.getBankAccountNumber(), e.getBankAccountHolderName(), e.getCreatedAt(), e.getVerifiedAt(),
                e.getLockedUntil());
    }
}
