package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.RegistryEntryId;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface PlotReviewRepository {

    /** The Idempotency-Key of an applied decision: which review it was for and what the request was. */
    record DecisionKey(PlotReviewId reviewId, String requestFingerprint) {
    }

    /** A plot and one of its shapes: the plot's current shape, or the one a listing copied (D113). */
    record PlotOnShape(RegistryEntryId registryEntryId, PlotShape shape) {
    }

    Optional<PlotReview> findById(PlotReviewId reviewId);

    /** Same as findById, holding a write lock on the review until the transaction ends. */
    Optional<PlotReview> lockById(PlotReviewId reviewId);

    /** The plot's OPEN or NEEDS_EVIDENCE review, if any; there is never more than one. */
    Optional<PlotReview> findOpenFor(RegistryEntryId registryEntryId);

    /** Reviews in one of {@code statuses}, oldest opened first, then by id. */
    default List<PlotReview> findByStatusOldestFirst(Collection<PlotReviewStatus> statuses, PageQuery page) {
        return findByStatusOldestFirst(statuses, null, null, page);
    }

    /**
     * Same, only reviews with {@code reason} among their reasons (null = any reason) whose plot's household label or
     * seller id contains {@code contains} (case-insensitive, % and _ literal; null = any) (listPlotReviews, #901).
     */
    List<PlotReview> findByStatusOldestFirst(Collection<PlotReviewStatus> statuses, PlotReviewReason reason,
                                             String contains, PageQuery page);

    default long countByStatus(Collection<PlotReviewStatus> statuses) {
        return countByStatus(statuses, null, null);
    }

    long countByStatus(Collection<PlotReviewStatus> statuses, PlotReviewReason reason, String contains);

    /**
     * Inserts a new review or updates the status, reasons and overlaps of a stored one (decisions are recorded
     * separately). A second open review for the same plot violates the database rule and surfaces as
     * WriteConflictException.
     */
    PlotReview save(PlotReview review);

    Optional<DecisionKey> findDecisionKey(String operatorId, String idempotencyKey);

    /**
     * Appends a decision with its Idempotency-Key; a second use of the key by the same Operator is
     * WriteConflictException.
     */
    void recordDecision(PlotReviewId reviewId, PlotReviewDecision decision, String idempotencyKey,
                        String requestFingerprint);

    /**
     * The latest review opened on each given shape of a plot (the open one if any, else the last opened), D113. A
     * review opened on another shape of the same plot is never returned; a shape that never had a review is absent
     * from the map.
     */
    Map<PlotOnShape, PlotReview> findLatestOn(Collection<PlotOnShape> shapes);
}
