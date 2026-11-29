package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.milestone.FundingCure;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface FundingCureRepository {
    record Candidate(String contractId, String milestoneId) {}

    Optional<FundingCure> find(String milestoneId);

    void save(String milestoneId, FundingCure cure);

    List<Candidate> findDue(Instant now, int limit);
}
