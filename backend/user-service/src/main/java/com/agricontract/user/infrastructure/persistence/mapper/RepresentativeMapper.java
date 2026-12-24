package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.RepresentativeChange;
import com.agricontract.user.domain.model.RepresentativeRequest;
import com.agricontract.user.infrastructure.persistence.entity.RepresentativeChangeJpaEntity;
import com.agricontract.user.infrastructure.persistence.entity.RepresentativeRequestJpaEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface RepresentativeMapper {

    default RepresentativeRequestJpaEntity toJpaEntity(RepresentativeRequest d) {
        RepresentativeRequestJpaEntity e = new RepresentativeRequestJpaEntity();
        e.setRequestId(d.requestId());
        e.setReviewId(d.reviewId());
        e.setTaxCode(d.taxCode());
        e.setOrganizationId(d.organizationId());
        e.setRepresentativeName(d.representativeName());
        e.setContact(d.contact());
        e.setRequestType(d.type());
        e.setMemberName(d.memberName());
        e.setMemberUserId(d.memberUserId());
        e.setDocumentIds(JsonColumns.write(d.documentIds()));
        e.setReceivedAt(d.receivedAt());
        return e;
    }

    default RepresentativeRequest toDomain(RepresentativeRequestJpaEntity e) {
        return new RepresentativeRequest(e.getRequestId(), e.getReviewId(), e.getTaxCode(), e.getOrganizationId(),
                e.getRepresentativeName(), e.getContact(), e.getRequestType(), e.getMemberName(),
                e.getMemberUserId(), JsonColumns.readStrings(e.getDocumentIds()), e.getReceivedAt());
    }

    default RepresentativeChangeJpaEntity toJpaEntity(RepresentativeChange d) {
        RepresentativeChangeJpaEntity e = new RepresentativeChangeJpaEntity();
        e.setChangeId(d.changeId());
        e.setReviewId(d.reviewId());
        e.setOrganizationId(d.organizationId());
        e.setSubmittedByUserId(d.submittedByUserId());
        e.setNewRepresentativeName(d.newRepresentativeName());
        e.setNewRepresentativeUserId(d.newRepresentativeUserId());
        e.setNewRepresentativeContact(d.newRepresentativeContact());
        e.setDocumentIds(JsonColumns.write(d.documentIds()));
        e.setSubmittedAt(d.submittedAt());
        return e;
    }

    default RepresentativeChange toDomain(RepresentativeChangeJpaEntity e) {
        return new RepresentativeChange(e.getChangeId(), e.getReviewId(), e.getOrganizationId(),
                e.getSubmittedByUserId(), e.getNewRepresentativeName(), e.getNewRepresentativeUserId(),
                e.getNewRepresentativeContact(), JsonColumns.readStrings(e.getDocumentIds()), e.getSubmittedAt());
    }
}
