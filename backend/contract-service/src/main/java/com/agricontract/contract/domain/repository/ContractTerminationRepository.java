package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.termination.ContractTermination;

import java.util.Optional;

/** contract_termination (V30, D105): inserted once with its remedy decision, never changed. */
public interface ContractTerminationRepository {

    void insert(ContractTermination termination);

    Optional<ContractTermination> findByRemedyDecisionId(String remedyDecisionId);
}
