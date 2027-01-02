package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;

import java.util.List;
import java.util.Optional;

/** BreachCase (V20 allegation, V21 decision). A milestone may have several over its life (V34, #240). */
public interface BreachCaseRepository {

    /** One page of the Arbitrator queue and the total of the filter. */
    record Page(List<BreachCase> content, long totalElements) {
    }

    /** Inserts a new case, inside the caller's transaction. */
    void insert(BreachCase breachCase);

    /** Persists a changed case (status, decision, computed resolution); must hold the lock of {@link #findByIdForUpdate}. */
    void update(BreachCase breachCase);

    /** The milestone's latest case. */
    Optional<BreachCase> findByMilestoneId(String milestoneId);

    /** Every case of the milestone, oldest first (#240). */
    List<BreachCase> findAllByMilestoneId(String milestoneId);

    /** #240: a SHORTFALL case of the contract still waits for a decision or for its contest window. */
    boolean existsUndecidedShortfall(String contractId);

    /** D128: the reasons of the contract's cases still undecided (not RESOLVED, or inside their contest window). */
    java.util.List<com.agricontract.contract.domain.model.breach.BreachReasonCode> undecidedReasons(String contractId);

    /** Plain read, no lock. */
    Optional<BreachCase> findById(String breachCaseId);

    Optional<BreachCase> findByIdForUpdate(String breachCaseId);

    /** Ids of the cases whose contest window is OPEN and has passed at {@code now}, oldest deadline first (GB-50). */
    List<String> findIdsWithExpiredContestWindow(java.time.Instant now, int limit);

    /**
     * The Arbitrator queue across all contracts, reportedAt newest first then breachCaseId. status may be null;
     * awaitingApproval keeps only cases that are not RESOLVED and carry a computedResolution.
     */
    Page findPage(BreachCaseStatus status, boolean awaitingApproval, int page, int size);

    /** Every case of one contract, force majeure claims included, reportedAt newest first then breachCaseId (#1052). */
    Page findPageByContractId(String contractId, int page, int size);

    /** Milestones with a case still to decide, in its contest window, or contested at any time. */
    java.util.Set<String> milestonesWithOpenCase(String contractId);
}
