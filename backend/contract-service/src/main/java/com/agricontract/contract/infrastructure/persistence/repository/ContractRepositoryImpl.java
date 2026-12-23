package com.agricontract.contract.infrastructure.persistence.repository;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.SignatureRepository;
import com.agricontract.contract.infrastructure.persistence.entity.ContractJpaEntity;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import com.agricontract.contract.domain.repository.PageQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ContractRepositoryImpl implements ContractRepository {

    private final ContractJpaRepository jpaRepo;
    private final ContractMapper mapper;
    private final SignatureRepository signatures;

    @Override
    @Transactional
    public Contract save(Contract contract) {
        var entity = mapper.toJpaEntity(contract);
        // Keep the version the aggregate was loaded with: a concurrent writer that saved first makes this update
        // fail with an optimistic-lock conflict instead of silently overwriting it.
        jpaRepo.findByContractId(contract.getContractId().value())
               .ifPresent(existing -> {
                   entity.setId(existing.getId());
                   entity.setVersion(contract.getVersion() != null ? contract.getVersion() : existing.getVersion());
               });
        jpaRepo.save(entity);
        return contract;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Contract> findById(ContractId contractId) {
        return jpaRepo.findByContractId(contractId.value())
                      .map(this::toDomain);
    }

    /**
     * Locks the contract row until the caller's transaction ends (SELECT ... FOR UPDATE). Everything read after it,
     * the signatures included, sees what concurrent writers on this contract committed before.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Contract> findByIdForUpdate(ContractId contractId) {
        return jpaRepo.findForUpdate(contractId.value()).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Contract> findByBuyerId(String buyerId) {
        return jpaRepo.findByBuyerId(buyerId).stream()
                      .map(this::toDomain)
                      .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Contract> findBySellerId(String sellerId) {
        return jpaRepo.findBySellerId(sellerId).stream()
                      .map(this::toDomain)
                      .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findExpiredOfferIds(Instant now, int limit) {
        return jpaRepo.findExpiredOfferIds(List.of(ContractStatus.OFFERED, ContractStatus.NEGOTIATING), now,
                PageRequest.of(0, limit));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Contract> findByStatus(ContractStatus status) {
        return jpaRepo.findByStatus(status).stream()
                      .map(this::toDomain)
                      .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Contract> findByBuyerId(String buyerId, ContractStatus status, PageQuery query) {
        Pageable pageable = pageable(query);
        Page<ContractJpaEntity> page = status != null
                ? jpaRepo.findByBuyerIdAndStatus(buyerId, status, pageable)
                : jpaRepo.findByBuyerId(buyerId, pageable);
        return page.getContent().stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Contract> findBySellerId(String sellerId, ContractStatus status, PageQuery query) {
        Pageable pageable = pageable(query);
        Page<ContractJpaEntity> page = status != null
                ? jpaRepo.findBySellerIdAndStatus(sellerId, status, pageable)
                : jpaRepo.findBySellerId(sellerId, pageable);
        return page.getContent().stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countByBuyerId(String buyerId, ContractStatus status) {
        return status != null
                ? jpaRepo.countByBuyerIdAndStatus(buyerId, status)
                : jpaRepo.countByBuyerId(buyerId);
    }

    @Override
    @Transactional(readOnly = true)
    public long countBySellerId(String sellerId, ContractStatus status) {
        return status != null
                ? jpaRepo.countBySellerIdAndStatus(sellerId, status)
                : jpaRepo.countBySellerId(sellerId);
    }

    private Contract toDomain(ContractJpaEntity entity) {
        return mapper.toDomain(entity, signatures.signedHashes(entity.getContractId()));
    }

    /** Fields a caller may sort by; anything else is a 400, never a 500 from Spring Data (#992). */
    static final java.util.Set<String> SORTABLE = java.util.Set.of("createdAt", "updatedAt");

    /** Always a total order (contractId last), so pages neither repeat nor skip rows; newest first by default. */
    private static Pageable pageable(PageQuery query) {
        if (query.sortBy() == null) {
            return PageRequest.of(query.page(), query.size(),
                    Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("contractId")));
        }
        if (!SORTABLE.contains(query.sortBy())) {
            throw new IllegalArgumentException("sortBy must be one of " + new java.util.TreeSet<>(SORTABLE));
        }
        return PageRequest.of(query.page(), query.size(),
                Sort.by(query.descending() ? Sort.Direction.DESC : Sort.Direction.ASC, query.sortBy())
                        .and(Sort.by(Sort.Order.asc("contractId"))));
    }
}
