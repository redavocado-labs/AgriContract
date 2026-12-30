package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.model.vo.ReviewOutcome;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

/**
 * One item of the OPERATOR queue (design §10.4, §10.6; proposeOrganizationReviewDecision, approveOrganizationReview).
 * Maker-checker: one OPERATOR proposes, a different one decides. REQUEST_DOCUMENTS, REJECT and
 * SEND_TO_ENHANCED_REVIEW take effect on the proposal; APPROVE waits for the checker, except for a
 * REPRESENTATIVE_REQUEST, which one OPERATOR verifies because it only reduces rights. A checker who sends it back,
 * new documents from the applicant, or the maker's account being locked (PROPOSER_LOCKED, §13.1) clears the
 * proposal: the next maker starts over.
 */
@Getter
public class OrganizationReview {

    public static final String PROPOSER_LOCKED = "PROPOSER_LOCKED";

    private final String reviewId;
    private final OrganizationReviewKind kind;
    private final String taxCode;
    private final String applicationId;
    private final String applicantUserId;
    private final Instant createdAt;
    private String existingOrganizationId;
    private OrganizationReviewStage stage;
    private String makerOperatorId;
    private ReviewProposal proposal;
    private Instant proposedAt;
    private String checkerOperatorId;
    private String checkerNote;
    private String overrideReason;
    private String cancellationReason;
    private Instant decidedAt;
    private final long version;

    private OrganizationReview(String reviewId, OrganizationReviewKind kind, String taxCode, String applicationId,
                               String applicantUserId, String existingOrganizationId, OrganizationReviewStage stage,
                               String makerOperatorId, ReviewProposal proposal, Instant proposedAt,
                               String checkerOperatorId, String checkerNote, String overrideReason,
                               String cancellationReason, Instant createdAt, Instant decidedAt, long version) {
        this.reviewId = Objects.requireNonNull(reviewId, "reviewId");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.taxCode = Objects.requireNonNull(taxCode, "taxCode");
        this.applicationId = applicationId;
        this.applicantUserId = applicantUserId;
        this.existingOrganizationId = existingOrganizationId;
        this.stage = Objects.requireNonNull(stage, "stage");
        this.makerOperatorId = makerOperatorId;
        this.proposal = proposal;
        this.proposedAt = proposedAt;
        this.checkerOperatorId = checkerOperatorId;
        this.checkerNote = checkerNote;
        this.overrideReason = overrideReason;
        this.cancellationReason = cancellationReason;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.decidedAt = decidedAt;
        this.version = version;
    }

    public static OrganizationReview ofApplication(String reviewId, OrganizationApplication application,
                                                   String existingOrganizationId, Instant at) {
        return new OrganizationReview(reviewId, OrganizationReviewKind.APPLICATION, application.getTaxCode(),
                application.getApplicationId(), application.getApplicantUserId(), existingOrganizationId,
                OrganizationReviewStage.WAITING_MAKER, null, null, null, null, null, null, null, at, null, 0);
    }

    /** A public representative request (design §10.5); organizationId is null when the tax code has none. */
    public static OrganizationReview ofRepresentativeRequest(String reviewId, String taxCode, String organizationId,
                                                             Instant at) {
        return new OrganizationReview(reviewId, OrganizationReviewKind.REPRESENTATIVE_REQUEST, taxCode, null, null,
                organizationId, OrganizationReviewStage.WAITING_MAKER, null, null, null, null, null, null, null, at,
                null, 0);
    }

    public static OrganizationReview ofRepresentativeChange(String reviewId, String taxCode, String organizationId,
                                                            String submittedByUserId, Instant at) {
        return new OrganizationReview(reviewId, OrganizationReviewKind.REPRESENTATIVE_CHANGE, taxCode, null,
                submittedByUserId, Objects.requireNonNull(organizationId, "organizationId"),
                OrganizationReviewStage.WAITING_MAKER, null, null, null, null, null, null, null, at, null, 0);
    }

    /** An authorization letter for a member of the organization (design §10.4). */
    public static OrganizationReview ofAuthorization(String reviewId, String taxCode, String organizationId,
                                                     String submittedByUserId, Instant at) {
        return new OrganizationReview(reviewId, OrganizationReviewKind.AUTHORIZATION, taxCode, null,
                submittedByUserId, Objects.requireNonNull(organizationId, "organizationId"),
                OrganizationReviewStage.WAITING_MAKER, null, null, null, null, null, null, null, at, null, 0);
    }

    /** Another bank account of the organization (requestProfileChange, design §10.6c). */
    public static OrganizationReview ofProfileChange(String reviewId, String taxCode, String organizationId,
                                                     String requestedByUserId, Instant at) {
        return new OrganizationReview(reviewId, OrganizationReviewKind.PROFILE_CHANGE, taxCode, null,
                requestedByUserId, Objects.requireNonNull(organizationId, "organizationId"),
                OrganizationReviewStage.WAITING_MAKER, null, null, null, null, null, null, null, at, null, 0);
    }

    public static OrganizationReview reconstitute(String reviewId, OrganizationReviewKind kind, String taxCode,
                                                  String applicationId, String applicantUserId,
                                                  String existingOrganizationId, OrganizationReviewStage stage,
                                                  String makerOperatorId, ReviewProposal proposal,
                                                  Instant proposedAt, String checkerOperatorId, String checkerNote,
                                                  String overrideReason, String cancellationReason,
                                                  Instant createdAt, Instant decidedAt, long version) {
        return new OrganizationReview(reviewId, kind, taxCode, applicationId, applicantUserId,
                existingOrganizationId, stage, makerOperatorId, proposal, proposedAt, checkerOperatorId, checkerNote,
                overrideReason, cancellationReason, createdAt, decidedAt, version);
    }

    /** Maker step. Allowed in WAITING_MAKER and ENHANCED_REVIEW. */
    public void propose(String operatorId, ReviewProposal proposal, Instant at) {
        if (stage != OrganizationReviewStage.WAITING_MAKER && stage != OrganizationReviewStage.ENHANCED_REVIEW) {
            throw conflict("The review is " + stage + "; a proposal needs WAITING_MAKER or ENHANCED_REVIEW");
        }
        if (proposal.outcome() == ReviewOutcome.REQUEST_DOCUMENTS && kind != OrganizationReviewKind.APPLICATION) {
            // only an application has a way to answer (addOrganizationApplicationDocuments)
            throw new IllegalArgumentException("REQUEST_DOCUMENTS applies to an APPLICATION only; reject with the"
                    + " reason so the sender can submit again");
        }
        this.makerOperatorId = Objects.requireNonNull(operatorId, "operatorId");
        this.proposal = Objects.requireNonNull(proposal, "proposal");
        this.proposedAt = Objects.requireNonNull(at, "at");
        this.cancellationReason = null;
        this.stage = switch (proposal.outcome()) {
            case APPROVE -> OrganizationReviewStage.WAITING_CHECKER;
            case REQUEST_DOCUMENTS -> OrganizationReviewStage.NEEDS_MORE_DOCUMENTS;
            case SEND_TO_ENHANCED_REVIEW -> OrganizationReviewStage.ENHANCED_REVIEW;
            case REJECT -> OrganizationReviewStage.REJECTED;
        };
        if (kind == OrganizationReviewKind.REPRESENTATIVE_REQUEST && stage == OrganizationReviewStage.WAITING_CHECKER) {
            // verifying a representative request only reduces rights: one OPERATOR is enough (design §10.5)
            stage = OrganizationReviewStage.APPROVED;
        }
        if (isDecided()) {
            decidedAt = at;
        }
    }

    /**
     * Checker step on a proposed APPROVE. A different OPERATOR (409 SAME_OPERATOR); approving although a source did
     * not match needs an override reason (400). Sending back returns the review to the makers.
     */
    public void decide(String operatorId, boolean approve, String note, String overrideReason, Instant at) {
        if (stage != OrganizationReviewStage.WAITING_CHECKER || proposal == null
                || proposal.outcome() != ReviewOutcome.APPROVE) {
            throw conflict("The review is " + stage + "; there is no proposal waiting for a checker");
        }
        if (operatorId.equals(makerOperatorId)) {
            throw new OrganizationReviewConflictException(OrganizationReviewConflictException.SAME_OPERATOR,
                    "The checker must be a different OPERATOR from the maker");
        }
        boolean overridden = overrideReason != null && !overrideReason.isBlank();
        if (approve && proposal.hasMismatch() && !overridden) {
            throw new IllegalArgumentException("overrideReason is required to approve although a check is MISMATCH");
        }
        this.checkerOperatorId = operatorId;
        this.checkerNote = note;
        if (approve) {
            this.overrideReason = overridden ? overrideReason.trim() : null;
            this.stage = OrganizationReviewStage.APPROVED;
            this.decidedAt = at;
        } else {
            clearProposal();
        }
    }

    /** The applicant sent the documents asked for: back to the makers. */
    public void documentsAdded() {
        if (stage != OrganizationReviewStage.NEEDS_MORE_DOCUMENTS) {
            throw conflict("The review is " + stage + "; it is not waiting for documents");
        }
        clearProposal();
    }

    /**
     * The maker's account was locked while the proposal waited for a checker (design §13.1): the proposal is
     * cancelled with PROPOSER_LOCKED and another OPERATOR proposes again. Unlocking restores nothing.
     *
     * @return false when nothing of this maker was waiting
     */
    public boolean cancelProposalOfLockedMaker(String lockedOperatorId) {
        if (stage != OrganizationReviewStage.WAITING_CHECKER || !lockedOperatorId.equals(makerOperatorId)) {
            return false;
        }
        clearProposal();
        this.cancellationReason = PROPOSER_LOCKED;
        return true;
    }

    /** A first application for a tax code that another approval turned into an organization meanwhile. */
    public void existingOrganization(String organizationId) {
        this.existingOrganizationId = organizationId;
    }

    public boolean isDecided() {
        return stage == OrganizationReviewStage.APPROVED || stage == OrganizationReviewStage.REJECTED;
    }

    private void clearProposal() {
        stage = OrganizationReviewStage.WAITING_MAKER;
        makerOperatorId = null;
        proposal = null;
        proposedAt = null;
        checkerOperatorId = null;
    }

    private static OrganizationReviewConflictException conflict(String message) {
        return new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT, message);
    }
}
