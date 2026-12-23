package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ContractRepository {
    Contract save(Contract contract);
    Optional<Contract> findById(ContractId contractId);
    /** Same, and holds the contract row lock until the caller's transaction ends (serialises signing). */
    Optional<Contract> findByIdForUpdate(ContractId contractId);
    List<Contract> findByBuyerId(String buyerId);
    List<Contract> findBySellerId(String sellerId);
    List<Contract> findByStatus(ContractStatus status);
    /** D139: ids of OFFERED/NEGOTIATING contracts past offerExpiresAt, earliest first; replacement drafts excluded. */
    List<String> findExpiredOfferIds(Instant now, int limit);
    List<Contract> find(ContractFilter filter, PageQuery page);
    long count(ContractFilter filter);
    /** Every match, newest first. */
    List<ContractSummary> findSummaries(ContractFilter filter);
}
