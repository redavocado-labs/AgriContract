package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationApplicationJpaEntity;
import org.mapstruct.Mapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface OrganizationApplicationMapper {

    default OrganizationApplicationJpaEntity toJpaEntity(OrganizationApplication d) {
        OrganizationApplicationJpaEntity e = new OrganizationApplicationJpaEntity();
        e.setApplicationId(d.getApplicationId());
        e.setApplicantUserId(d.getApplicantUserId());
        e.setTaxCode(d.getTaxCode());
        e.setOrganizationType(d.getOrganizationType());
        e.setTradingRole(d.getTradingRole());
        e.setApplicantCapacity(d.getApplicantCapacity());
        e.setLegalRepresentativeName(d.getLegalRepresentativeName());
        e.setLegalRepresentativeContact(d.getLegalRepresentativeContact());
        e.setRequestedPermissions(joinPermissions(d.getRequestedPermissions()));
        e.setAuthorizationExpiresOn(d.getAuthorizationExpiresOn());
        e.setBankCode(d.getBankCode());
        e.setBankAccountNumber(d.getBankAccountNumber());
        e.setBankAccountHolderName(d.getBankAccountHolderName());
        e.setConfirmedTaxLookup(d.isConfirmedTaxLookup());
        e.setConfirmedBankAccount(d.isConfirmedBankAccount());
        e.setSubmittedAt(d.getSubmittedAt());
        copyState(d, e);
        return e;
    }

    /** The fields an update may change. */
    default void copyState(OrganizationApplication d, OrganizationApplicationJpaEntity e) {
        e.setStatus(d.getStatus());
        e.setRequestedDocuments(JsonColumns.write(d.getRequestedDocuments()));
        e.setRejectionReason(d.getRejectionReason());
        e.setDecidedAt(d.getDecidedAt());
        e.setDocumentIds(new ArrayList<>(d.getDocumentIds()));
    }

    default OrganizationApplication toDomain(OrganizationApplicationJpaEntity e) {
        return OrganizationApplication.reconstitute(e.getApplicationId(), e.getApplicantUserId(), e.getTaxCode(),
                e.getOrganizationType(), e.getTradingRole(), e.getApplicantCapacity(),
                e.getLegalRepresentativeName(), e.getLegalRepresentativeContact(),
                splitPermissions(e.getRequestedPermissions()), e.getAuthorizationExpiresOn(), e.getBankCode(),
                e.getBankAccountNumber(), e.getBankAccountHolderName(), e.isConfirmedTaxLookup(),
                e.isConfirmedBankAccount(), e.getSubmittedAt(),
                new ArrayList<>(e.getDocumentIds()), e.getStatus(), JsonColumns.readStrings(e.getRequestedDocuments()),
                e.getRejectionReason(), e.getDecidedAt());
    }

    static String joinPermissions(Set<OrganizationPermission> permissions) {
        return permissions.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
    }

    static Set<OrganizationPermission> splitPermissions(String joined) {
        Set<OrganizationPermission> permissions = EnumSet.noneOf(OrganizationPermission.class);
        if (joined != null && !joined.isBlank()) {
            Arrays.stream(joined.split(",")).map(OrganizationPermission::valueOf).forEach(permissions::add);
        }
        return permissions;
    }
}
