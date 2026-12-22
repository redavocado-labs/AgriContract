package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationAuditEventJpaEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OrganizationAuditEventMapper {

    default OrganizationAuditEventJpaEntity toJpaEntity(OrganizationAuditEvent d) {
        OrganizationAuditEventJpaEntity e = new OrganizationAuditEventJpaEntity();
        e.setActorId(d.actorId());
        e.setActorRole(d.actorRole());
        e.setAction(d.action());
        e.setOrganizationId(d.organizationId());
        e.setApplicationId(d.applicationId());
        e.setReviewId(d.reviewId());
        e.setReason(d.reason());
        e.setDetails(JsonColumns.write(d.details()));
        e.setOccurredAt(d.occurredAt());
        return e;
    }
}
