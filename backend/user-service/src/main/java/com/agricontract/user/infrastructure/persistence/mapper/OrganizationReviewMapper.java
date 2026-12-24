package com.agricontract.user.infrastructure.persistence.mapper;

import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.ReviewCheck;
import com.agricontract.user.domain.model.ReviewProposal;
import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewCheckSubject;
import com.agricontract.user.domain.model.vo.ReviewOutcome;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationReviewJpaEntity;
import com.fasterxml.jackson.core.type.TypeReference;
import org.mapstruct.Mapper;

import java.time.Instant;
import java.util.List;

@Mapper(componentModel = "spring")
public interface OrganizationReviewMapper {

    default OrganizationReviewJpaEntity toJpaEntity(OrganizationReview d) {
        OrganizationReviewJpaEntity e = new OrganizationReviewJpaEntity();
        e.setReviewId(d.getReviewId());
        e.setKind(d.getKind());
        e.setTaxCode(d.getTaxCode());
        e.setApplicationId(d.getApplicationId());
        e.setApplicantUserId(d.getApplicantUserId());
        e.setCreatedAt(d.getCreatedAt());
        copyState(d, e);
        return e;
    }

    /** The fields an update may change; version stays with the entity. */
    default void copyState(OrganizationReview d, OrganizationReviewJpaEntity e) {
        e.setExistingOrganizationId(d.getExistingOrganizationId());
        e.setStage(d.getStage());
        e.setMakerOperatorId(d.getMakerOperatorId());
        e.setProposal(d.getProposal() == null ? null : JsonColumns.write(StoredProposal.of(d.getProposal())));
        e.setProposedAt(d.getProposedAt());
        e.setCheckerOperatorId(d.getCheckerOperatorId());
        e.setCheckerNote(d.getCheckerNote());
        e.setOverrideReason(d.getOverrideReason());
        e.setCancellationReason(d.getCancellationReason());
        e.setDecidedAt(d.getDecidedAt());
    }

    default OrganizationReview toDomain(OrganizationReviewJpaEntity e) {
        ReviewProposal proposal = e.getProposal() == null ? null
                : JsonColumns.read(e.getProposal(), new TypeReference<StoredProposal>() { }).toDomain();
        return OrganizationReview.reconstitute(e.getReviewId(), e.getKind(), e.getTaxCode(), e.getApplicationId(),
                e.getApplicantUserId(), e.getExistingOrganizationId(), e.getStage(), e.getMakerOperatorId(),
                proposal, e.getProposedAt(), e.getCheckerOperatorId(), e.getCheckerNote(), e.getOverrideReason(),
                e.getCancellationReason(), e.getCreatedAt(), e.getDecidedAt(), e.getVersion());
    }

    // The proposal column's JSON: the contract's OrganizationReviewProposal field names.
    record StoredProposal(ReviewOutcome outcome, List<StoredCheck> checks, List<String> requestedDocuments,
                          String reason) {
        static StoredProposal of(ReviewProposal p) {
            return new StoredProposal(p.outcome(), p.checks().stream()
                    .map(c -> new StoredCheck(c.subject(), c.source(), c.result(), c.checkedAt())).toList(),
                    p.requestedDocuments(), p.reason());
        }

        ReviewProposal toDomain() {
            return new ReviewProposal(outcome, checks.stream()
                    .map(c -> new ReviewCheck(c.subject(), c.source(), c.result(), c.checkedAt())).toList(),
                    requestedDocuments, reason);
        }
    }

    record StoredCheck(ReviewCheckSubject subject, String source, ReviewCheckResult result, Instant checkedAt) {
    }
}
