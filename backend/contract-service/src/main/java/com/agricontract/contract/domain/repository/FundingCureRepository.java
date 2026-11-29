package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface FundingCureRepository {
    record Candidate(String contractId, String milestoneId) {}

    Optional<FundingCure> find(String milestoneId);

    void save(String milestoneId, FundingCure cure);

    List<Candidate> findDue(Instant now, int limit);

    /** One FUNDING_FAILED milestone of an ACTIVE contract; cure is null for a bank or system failure only. */
    record Failure(String contractId, String milestoneId, int milestoneIndex, String buyerOrgName,
                   String sellerOrgName, VndAmount batchAmount, String failureReason, FundingCure cure) {}

    record FailurePage(List<Failure> content, long totalElements) {}

    /**
     * listMilestoneFundingFailures (#239): running and decided windows by deadline, then paused windows, then failures
     * without a window, each tie broken by milestoneId.
     */
    FailurePage findFailures(int page, int size);
}
