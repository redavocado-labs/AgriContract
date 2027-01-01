package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.history.TermsRevision;

import java.util.List;

/** contract_terms_revision (V42): append-only. */
public interface TermsRevisionRepository {
    /** Inside the transaction that changes the terms. */
    void append(TermsRevision revision);

    /** Newest first. */
    List<TermsRevision> findByContractId(String contractId);
}
