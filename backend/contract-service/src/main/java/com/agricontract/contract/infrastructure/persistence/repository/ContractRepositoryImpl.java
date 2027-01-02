package com.agricontract.contract.infrastructure.persistence.repository;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ContractSummary;
import com.agricontract.contract.domain.repository.PageQuery;
import com.agricontract.contract.domain.repository.SignatureRepository;
import com.agricontract.contract.infrastructure.persistence.entity.ContractJpaEntity;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class ContractRepositoryImpl implements ContractRepository {

    private final ContractJpaRepository jpaRepo;
    private final ContractMapper mapper;
    private final SignatureRepository signatures;
    private final JdbcTemplate jdbc;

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
    public List<Contract> find(ContractFilter filter, PageQuery page) {
        Where where = where(filter);
        List<Object> args = new ArrayList<>(where.args());
        args.add(page.size());
        args.add((long) page.page() * page.size());
        List<String> ids = jdbc.queryForList("SELECT c.contract_id FROM contracts c WHERE " + where.sql()
                + " ORDER BY " + orderBy(page) + " LIMIT ? OFFSET ?", String.class, args.toArray());
        return load(ids);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Contract> findOpenOf(String participantId) {
        return load(jdbc.queryForList("SELECT c.contract_id FROM contracts c WHERE (c.buyer_id = ? OR c.seller_id = ?)"
                + " AND c.terms_snapshot IS NOT NULL AND (c.status IN ('OFFERED', 'NEGOTIATING', 'ACTIVE') OR EXISTS ("
                + "SELECT 1 FROM breach_case b WHERE b.contract_id = c.contract_id AND b.contest_status = 'OPEN'))",
                String.class, participantId, participantId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<ContractStatus, Long> countByStatus(String participantId, SignerRole role) {
        Where where = where(new ContractFilter(participantId, role, null, null, null, null, null, null, null));
        Map<ContractStatus, Long> counts = new EnumMap<>(ContractStatus.class);
        jdbc.query("SELECT c.status, COUNT(*) AS n FROM contracts c WHERE " + where.sql() + " GROUP BY c.status",
                rs -> {
                    counts.put(ContractStatus.valueOf(rs.getString("status")), rs.getLong("n"));
                }, where.args().toArray());
        return counts;
    }

    /** In the order of {@code ids}. */
    private List<Contract> load(List<String> ids) {
        Map<String, ContractJpaEntity> byId = jpaRepo.findByContractIdIn(ids).stream()
                .collect(Collectors.toMap(ContractJpaEntity::getContractId, Function.identity()));
        return ids.stream().map(byId::get).map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long count(ContractFilter filter) {
        Where where = where(filter);
        return jdbc.queryForObject("SELECT COUNT(*) FROM contracts c WHERE " + where.sql(), Long.class,
                where.args().toArray());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ContractSummary> findSummaries(ContractFilter filter) {
        Where where = where(filter);
        return jdbc.query("SELECT c.contract_id, c.created_at, c.status, c.buyer_id, c.product_name,"
                + " c.buyer_org_name, c.seller_org_name, c.quantity, c.quantity_unit, c.agreed_price, c.currency,"
                + " c.delivery_deadline FROM contracts c WHERE " + where.sql() + " ORDER BY " + NEWEST_FIRST,
                (rs, row) -> new ContractSummary(rs.getString("contract_id"),
                        rs.getObject("created_at", LocalDateTime.class).atZone(ZoneId.systemDefault()).toInstant(),
                        ContractStatus.valueOf(rs.getString("status")), rs.getString("buyer_id"),
                        rs.getString("product_name"), rs.getString("buyer_org_name"), rs.getString("seller_org_name"),
                        rs.getBigDecimal("quantity"), rs.getString("quantity_unit"), rs.getBigDecimal("agreed_price"),
                        rs.getString("currency"), rs.getObject("delivery_deadline", LocalDate.class)),
                where.args().toArray());
    }

    private record Where(String sql, List<Object> args) {
    }

    private static Where where(ContractFilter f) {
        StringBuilder sql = new StringBuilder();
        List<Object> args = new ArrayList<>();
        BiConsumer<String, List<?>> and = (condition, values) -> {
            sql.append(sql.isEmpty() ? "" : " AND ").append(condition);
            args.addAll(values);
        };
        String me = f.participantId();
        if (f.role() == null) {
            and.accept("(c.buyer_id = ? OR c.seller_id = ?)", List.of(me, me));
        } else {
            and.accept(f.role() == SignerRole.BUYER ? "c.buyer_id = ?" : "c.seller_id = ?", List.of(me));
        }
        if (f.status() != null) {
            and.accept("c.status = ?", List.of(f.status().name()));
        }
        if (f.listingId() != null) {
            and.accept("c.listing_id = ?", List.of(f.listingId()));
        }
        if (f.counterpartyId() != null) {
            and.accept("CASE WHEN c.buyer_id = ? THEN c.seller_id ELSE c.buyer_id END = ?",
                    List.of(me, f.counterpartyId()));
        }
        if (f.text() != null) {
            // the column collation ignores case; '!' escapes the caller's own wildcards
            String like = "%" + f.text().replaceAll("[!%_]", "!$0") + "%";
            and.accept("(c.product_name LIKE ? ESCAPE '!' OR CASE WHEN c.buyer_id = ? THEN c.seller_org_name"
                    + " ELSE c.buyer_org_name END LIKE ? ESCAPE '!')", List.of(like, me, like));
        }
        // created_at is written by @CreationTimestamp in the JVM's zone
        if (f.createdFrom() != null) {
            and.accept("c.created_at >= ?", List.of(LocalDateTime.ofInstant(f.createdFrom(), ZoneId.systemDefault())));
        }
        if (f.createdBefore() != null) {
            and.accept("c.created_at < ?", List.of(LocalDateTime.ofInstant(f.createdBefore(), ZoneId.systemDefault())));
        }
        if (Boolean.TRUE.equals(f.needsMySignature())) {
            and.accept("c.status IN ('OFFERED', 'NEGOTIATING') AND c.signed_content_hash IS NOT NULL AND NOT EXISTS ("
                    + "SELECT 1 FROM signature s WHERE s.contract_id = c.contract_id"
                    + " AND s.signer_role = CASE WHEN c.buyer_id = ? THEN 'BUYER' ELSE 'SELLER' END"
                    + " AND s.signed_content_hash = c.signed_content_hash)", List.of(me));
        }
        return new Where(sql.toString(), args);
    }

    private Contract toDomain(ContractJpaEntity entity) {
        return mapper.toDomain(entity, signatures.signedHashes(entity.getContractId()));
    }

    /** Fields a caller may sort by; anything else is a 400, never a 500 from the database (#992). */
    private static final Map<String, String> SORTABLE =
            new TreeMap<>(Map.of("createdAt", "c.created_at", "updatedAt", "c.updated_at"));
    private static final String NEWEST_FIRST = "c.created_at DESC, c.contract_id";
    /**
     * The earliest delivery still to come: of the milestones once there are any, of the terms before that. Contracts
     * that ended, or have nothing left to deliver, come last, newest first.
     */
    private static final String NEXT_DELIVERY_DATE = "CASE WHEN c.status NOT IN ('OFFERED', 'NEGOTIATING', 'SIGNED',"
            + " 'ACTIVE') THEN NULL WHEN EXISTS (SELECT 1 FROM milestone m WHERE m.contract_id = c.contract_id)"
            + " THEN (SELECT MIN(m.expected_delivery_date) FROM milestone m WHERE m.contract_id = c.contract_id"
            + " AND m.status <> 'SETTLED') ELSE (SELECT MIN(t.d) FROM JSON_TABLE(c.terms_snapshot,"
            + " '$.milestoneSchedule[*]' COLUMNS (d DATE PATH '$.expectedDeliveryDate')) t) END";
    private static final String NEXT_DELIVERY = NEXT_DELIVERY_DATE + " IS NULL, " + NEXT_DELIVERY_DATE + ", "
            + NEWEST_FIRST;

    /** Always a total order (contract_id last), so pages neither repeat nor skip rows; newest first by default. */
    private static String orderBy(PageQuery page) {
        if (page.sortBy() == null) {
            return NEWEST_FIRST;
        }
        if (PageQuery.NEXT_DELIVERY.equals(page.sortBy())) {
            return NEXT_DELIVERY;
        }
        String column = SORTABLE.get(page.sortBy());
        if (column == null) {
            throw new IllegalArgumentException("sortBy must be one of " + SORTABLE.keySet());
        }
        return column + (page.descending() ? " DESC" : " ASC") + ", c.contract_id";
    }
}
