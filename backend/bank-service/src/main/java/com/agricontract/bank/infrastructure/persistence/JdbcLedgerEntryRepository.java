package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.domain.exception.DuplicateLedgerEntryException;
import com.agricontract.bank.domain.model.EntryType;
import com.agricontract.bank.domain.model.FundType;
import com.agricontract.bank.domain.model.LedgerEntry;
import com.agricontract.bank.domain.model.Money;
import com.agricontract.bank.domain.model.NegativeLedgerPool;
import com.agricontract.bank.domain.repository.LedgerEntryFilter;
import com.agricontract.bank.domain.repository.LedgerEntryRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

// Plain JDBC on purpose: the runtime account only has SELECT, INSERT, so there is no ORM that could try an UPDATE.
@Repository
public class JdbcLedgerEntryRepository implements LedgerEntryRepository {

    private static final String INSERT = """
            INSERT INTO ledger_entry (entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type,
                                      fund_type, remedy_decision_id, remedy_leg_id, amount, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?, CURRENT_TIMESTAMP(6)))
            """;
    private static final String SELECT_BY_SOURCE = """
            SELECT entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type, fund_type,
                   remedy_decision_id, remedy_leg_id, amount, created_at
            FROM ledger_entry WHERE source_event_id = ?
            """;
    private static final String SELECT_BY_REMEDY_LEG = """
            SELECT entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type, fund_type,
                   remedy_decision_id, remedy_leg_id, amount, created_at
            FROM ledger_entry WHERE remedy_leg_id = ?
            """;
    // Generate the SQL CASE from EntryType so the domain and query use the same signs.
    private static final String NEGATIVE_POOLS = """
            SELECT contract_id, fund_type, milestone_id,
                   SUM(amount * CASE entry_type %s END) AS balance
            FROM ledger_entry
            GROUP BY contract_id, fund_type, milestone_id
            HAVING balance < 0
            ORDER BY contract_id, fund_type, milestone_id
            """.formatted(Arrays.stream(EntryType.values())
            .map(type -> "WHEN '%s' THEN %s".formatted(type.name(), type.signum()))
            .collect(Collectors.joining(" ")));

    private static final String REMEDY_LEG_KEY = "uk_ledger_remedy_leg";
    private static final String SOURCE_EVENT_KEY = "uk_ledger_source_event";

    private static final RowMapper<LedgerEntry> ROW = (rs, rowNum) -> LedgerEntry.reconstitute(
            rs.getString("entry_id"),
            rs.getString("source_event_id"),
            rs.getString("contract_id"),
            rs.getString("milestone_id"),
            rs.getString("user_id"),
            EntryType.valueOf(rs.getString("entry_type")),
            FundType.valueOf(rs.getString("fund_type")),
            rs.getString("remedy_decision_id"),
            rs.getString("remedy_leg_id"),
            new Money(rs.getBigDecimal("amount")),
            rs.getTimestamp("created_at").toInstant());

    private final JdbcTemplate jdbc;

    public JdbcLedgerEntryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(LedgerEntry entry) {
        try {
            jdbc.update(INSERT,
                    entry.getEntryId(),
                    entry.getSourceEventId(),
                    entry.getContractId(),
                    entry.getMilestoneId(),
                    entry.getUserId(),
                    entry.getEntryType().name(),
                    entry.getFundType().name(),
                    entry.getRemedyDecisionId(),
                    entry.getRemedyLegId(),
                    entry.getAmount().amount(),
                    entry.getCreatedAt() == null ? null : Timestamp.from(entry.getCreatedAt()));
        } catch (DuplicateKeyException e) {
            // Only a repeated source event is an idempotent replay; any other unique key is a real conflict.
            if (e.getMessage() != null && e.getMessage().contains(SOURCE_EVENT_KEY)) {
                throw new DuplicateLedgerEntryException(entry.getSourceEventId());
            }
            if (e.getMessage() != null && e.getMessage().contains(REMEDY_LEG_KEY)) {
                throw DuplicateLedgerEntryException.forRemedyLeg(entry.getRemedyLegId());
            }
            throw e;
        }
    }

    @Override
    public Optional<LedgerEntry> findBySourceEventId(String sourceEventId) {
        return jdbc.query(SELECT_BY_SOURCE, ROW, sourceEventId).stream().findFirst();
    }

    @Override
    public Optional<LedgerEntry> findByRemedyLegId(String remedyLegId) {
        return jdbc.query(SELECT_BY_REMEDY_LEG, ROW, remedyLegId).stream().findFirst();
    }

    @Override
    public List<NegativeLedgerPool> findNegativePools() {
        return jdbc.query(NEGATIVE_POOLS, (rs, rowNum) -> new NegativeLedgerPool(
                rs.getString("contract_id"), FundType.valueOf(rs.getString("fund_type")),
                rs.getString("milestone_id"), rs.getBigDecimal("balance")));
    }

    @Override
    public List<LedgerEntry> search(LedgerEntryFilter filter) {
        StringBuilder sql = new StringBuilder("""
                SELECT entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type, fund_type,
                       remedy_decision_id, remedy_leg_id, amount, created_at
                FROM ledger_entry WHERE 1 = 1""");
        List<Object> args = new ArrayList<>();
        if (filter.contractId() != null) {
            sql.append(" AND contract_id = ?");
            args.add(filter.contractId());
        }
        if (filter.participantId() != null) {
            sql.append(" AND user_id = ?");
            args.add(filter.participantId());
        }
        if (filter.remedyDecisionId() != null) {
            sql.append(" AND remedy_decision_id = ?");
            args.add(filter.remedyDecisionId());
        }
        if (filter.from() != null && filter.to() != null) {
            sql.append(" AND created_at >= ? AND created_at < ?");
            args.add(Timestamp.from(filter.from()));
            args.add(Timestamp.from(filter.to()));
        }
        sql.append(" ORDER BY created_at, entry_id");
        return jdbc.query(sql.toString(), ROW, args.toArray());
    }
}
