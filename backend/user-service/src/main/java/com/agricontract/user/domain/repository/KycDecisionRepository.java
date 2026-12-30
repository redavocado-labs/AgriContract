package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.KycDecision;

import java.util.List;

public interface KycDecisionRepository {

    // Append-only. Caller's transaction: the decision and its history row commit together.
    void append(KycDecision decision);

    // Newest first.
    List<KycDecision> findByUser(String userId);
}
