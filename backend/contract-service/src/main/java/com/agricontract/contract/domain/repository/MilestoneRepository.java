package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.milestone.Milestone;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Milestones (milestone-escrow design §2.2): one row per batch, saved apart from the Contract row. */
public interface MilestoneRepository {

    /** The milestones of a contract that just became ACTIVE. Fails if the contract already has any. */
    void insertAll(List<Milestone> milestones);

    /** Persists a changed milestone; must hold the row lock taken by {@link #findByIdForUpdate}. */
    void update(Milestone milestone);

    Optional<Milestone> findByIdForUpdate(String milestoneId);

    /** Plain read, no lock. */
    Optional<Milestone> findById(String milestoneId);

    List<Milestone> findByContractId(String contractId);

    Optional<String> findContractIdOf(String milestoneId);

    /**
     * Ids of NOT_REQUESTED milestones of ACTIVE contracts whose fundingScheduledDate is on or before {@code today},
     * oldest date first.
     */
    List<String> findIdsDueForFunding(LocalDate today, int limit);

    /**
     * One page of BUYER_RECEIVED milestones of ACTIVE contracts (D78 auto-confirm candidates), ordered by id and
     * starting after {@code afterMilestoneId} ({@code ""} for the first page). Paging by id lets the caller walk past
     * milestones it skips (not due yet, inspection pending), which stay in the set.
     */
    List<String> findIdsBuyerReceivedOfActiveContracts(String afterMilestoneId, int limit);

    /** Ids of AWAITING_SELLER_RESPONSE milestones of ACTIVE contracts, oldest flag first (D82 seller-silence candidates). */
    List<String> findIdsAwaitingSellerResponseOfActiveContracts(int limit);

    /** D96: SELLER_WEIGHED milestones of ACTIVE contracts not yet given the receive reminder, oldest weigh first. */
    List<String> findIdsWeighedNotReceiveRemindedOfActiveContracts(int limit);

    /**
     * D96: milestones of ACTIVE contracts not funding-requested yet and not yet given the funding reminder, whose
     * funding date is on or before {@code scheduledUpTo}, earliest first.
     */
    List<String> findIdsNotFundingRemindedOfActiveContracts(LocalDate scheduledUpTo, int limit);

    /** Sets buyer_receive_reminded_at once; false when it was already set (another poll reminded it). */
    boolean claimBuyerReceiveReminder(String milestoneId, java.time.Instant at);

    /** Sets funding_reminded_at once; false when it was already set. */
    boolean claimFundingReminder(String milestoneId, java.time.Instant at);
}
