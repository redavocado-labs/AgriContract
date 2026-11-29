package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecisionRecord;

import java.util.List;
import java.util.Optional;

/** force_majeure_claim and force_majeure_decision (V35, D127). Writes run inside the caller's transaction. */
public interface ForceMajeureClaimRepository {

    void insert(ForceMajeureClaim claim);

    /** Persists decision, finalAt and appliedAt; the caller holds the claim's BreachCase row lock. */
    void update(ForceMajeureClaim claim);

    Optional<ForceMajeureClaim> findById(String forceMajeureClaimId);

    /** Every claim of the milestone, oldest first. */
    List<ForceMajeureClaim> findByMilestoneId(String milestoneId);

    /** The claim still holding this #240 case's decision (not applied yet), if any. */
    Optional<ForceMajeureClaim> findHolding(String breachCaseId);

    /** Ids of the claims whose decision is final but not applied yet (a funding lock was in flight), oldest first. */
    List<String> findIdsFinalNotApplied(int limit);

    void appendDecision(ForceMajeureDecisionRecord decision);

    int countDecisions(String forceMajeureClaimId);

    /** One page of the ARBITRATOR queue: the claims whose BreachCase is REPORTED or UNDER_REVIEW, oldest first. */
    Page findOpenPage(int page, int size);

    record Page(List<ForceMajeureClaim> content, long totalElements) {
    }
}
