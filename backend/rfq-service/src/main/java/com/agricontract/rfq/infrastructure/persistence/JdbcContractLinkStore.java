package com.agricontract.rfq.infrastructure.persistence;

import com.agricontract.rfq.application.dto.ContractTotals;
import com.agricontract.rfq.application.port.ContractLinkStore;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * One row per contract. The stage only moves forward (OFFERED 1 < SIGNED 2 < ENDED 3); rfq_id and quantity keep
 * the first non-null value, so contract.created arriving after contract.signed still links the RFQ.
 */
@Repository
public class JdbcContractLinkStore implements ContractLinkStore {

    private static final String RANK = "CASE %s WHEN 'OFFERED' THEN 1 WHEN 'SIGNED' THEN 2 ELSE 3 END";

    private final JdbcTemplate jdbc;

    public JdbcContractLinkStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void apply(UUID contractId, UUID rfqId, BigDecimal quantityKg, Stage stage) {
        jdbc.update("""
                INSERT INTO rfq_contract_link (contract_id, rfq_id, quantity_kg, stage) VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    rfq_id = COALESCE(rfq_contract_link.rfq_id, VALUES(rfq_id)),
                    quantity_kg = COALESCE(rfq_contract_link.quantity_kg, VALUES(quantity_kg)),
                    stage = IF(%s > %s, VALUES(stage), rfq_contract_link.stage)"""
                        .formatted(RANK.formatted("VALUES(stage)"), RANK.formatted("rfq_contract_link.stage")),
                contractId.toString(), rfqId == null ? null : rfqId.toString(), quantityKg, stage.name());
    }

    @Override
    public ContractTotals totals(UUID rfqId) {
        return totals(List.of(rfqId)).getOrDefault(rfqId, ContractTotals.NONE);
    }

    @Override
    public Map<UUID, ContractTotals> totals(Collection<UUID> rfqIds) {
        Map<UUID, ContractTotals> totals = new HashMap<>();
        if (rfqIds.isEmpty()) {
            return totals;
        }
        String in = rfqIds.stream().map(id -> "?").collect(Collectors.joining(", "));
        jdbc.query("""
                SELECT rfq_id,
                       COALESCE(SUM(CASE WHEN stage = 'OFFERED' THEN quantity_kg END), 0) AS offered,
                       COALESCE(SUM(CASE WHEN stage = 'SIGNED' THEN quantity_kg END), 0) AS signed
                  FROM rfq_contract_link WHERE rfq_id IN (%s) GROUP BY rfq_id""".formatted(in),
                rs -> {
                    totals.put(UUID.fromString(rs.getString("rfq_id")), new ContractTotals(
                            rs.getBigDecimal("offered").stripTrailingZeros(),
                            rs.getBigDecimal("signed").stripTrailingZeros()));
                }, rfqIds.stream().map(UUID::toString).toArray());
        return totals;
    }
}
