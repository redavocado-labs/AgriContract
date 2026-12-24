package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;

import java.util.List;
import java.util.Optional;

public interface OrganizationReviewRepository {

    // Caller's transaction.
    void insert(OrganizationReview review);

    // Caller's transaction; the review must have been loaded with lockById in it.
    void update(OrganizationReview review);

    Optional<OrganizationReview> findById(String reviewId);

    // SELECT ... FOR UPDATE. Caller's transaction.
    Optional<OrganizationReview> lockById(String reviewId);

    Optional<OrganizationReview> findByApplication(String applicationId);

    // Proposals of this maker waiting for a checker, locked. Caller's transaction.
    List<OrganizationReview> lockWaitingCheckerByMaker(String makerOperatorId);

    // A review of this kind and organization not APPROVED or REJECTED yet.
    boolean existsOpen(OrganizationReviewKind kind, String organizationId);

    // The KYC document is evidence of an application or a change of representative whose review is not REJECTED
    // (open or APPROVED): it must be kept (design §10.7).
    boolean documentInUse(String documentId);

    // kind and stage: null for any. Oldest first, so the queue is worked in submission order. page is zero-based.
    UserProfileRepository.PageSlice<OrganizationReview> page(OrganizationReviewKind kind,
                                                             OrganizationReviewStage stage, int page, int size);
}
