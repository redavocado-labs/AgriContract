package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;

import java.util.List;

/** mutual_termination_proposal (V31, D105). The caller holds the contract row lock. */
public interface MutualTerminationProposalRepository {

    void insert(MutualTerminationProposal proposal);

    /** Every proposal of the contract, oldest first. */
    List<MutualTerminationProposal> findByContractId(String contractId);

    /** Sets confirmed_at; nothing else of the proposal changes. */
    void markConfirmed(MutualTerminationProposal confirmed);
}
