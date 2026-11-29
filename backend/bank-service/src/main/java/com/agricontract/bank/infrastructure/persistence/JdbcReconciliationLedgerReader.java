package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.application.port.ReconciliationLedgerReader;
import com.agricontract.bank.domain.model.EntryType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Repository
public class JdbcReconciliationLedgerReader implements ReconciliationLedgerReader {
    private final JdbcTemplate jdbc;

    public JdbcReconciliationLedgerReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> findActiveContracts(Instant from, Instant to) {
        return jdbc.queryForList("""
                SELECT DISTINCT contract_id FROM ledger_entry
                WHERE created_at >= ? AND created_at < ?
                ORDER BY contract_id
                """, String.class, Timestamp.from(from), Timestamp.from(to));
    }

    @Override
    public Map<EntryType, BigDecimal> sumMilestonePayments(String contractId, String milestoneId) {
        return jdbc.query("""
                SELECT entry_type, SUM(amount) FROM ledger_entry
                WHERE contract_id = ? AND milestone_id = ? AND fund_type = 'MILESTONE_PAYMENT'
                  AND entry_type IN ('RELEASE_TO_SELLER', 'REFUND_TO_BUYER')
                GROUP BY entry_type
                """, rs -> {
            Map<EntryType, BigDecimal> amounts = new EnumMap<>(EntryType.class);
            while (rs.next()) {
                amounts.put(EntryType.valueOf(rs.getString(1)), rs.getBigDecimal(2));
            }
            return amounts;
        }, contractId, milestoneId);
    }

    @Override
    public BigDecimal sumPenalty(String contractId, String milestoneId, String remedyDecisionId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0.00) FROM ledger_entry
                WHERE contract_id = ? AND milestone_id = ? AND remedy_decision_id = ?
                  AND entry_type = 'CONTRACTUAL_PENALTY' AND fund_type = 'MILESTONE_PAYMENT'
                """, BigDecimal.class, contractId, milestoneId, remedyDecisionId);
    }
}
