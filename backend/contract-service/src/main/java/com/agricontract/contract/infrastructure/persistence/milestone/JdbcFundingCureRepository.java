package com.agricontract.contract.infrastructure.persistence.milestone;

import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.FundingCureRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class JdbcFundingCureRepository implements FundingCureRepository {
    private final JdbcTemplate jdbc;

    @Override
    public Optional<FundingCure> find(String milestoneId) {
        return jdbc.query("""
                SELECT deadline, paused_at, decided_at FROM milestone_funding_cure WHERE milestone_id = ?
                """, (row, i) -> new FundingCure(instant(row.getTimestamp("deadline")),
                instant(row.getTimestamp("paused_at")), instant(row.getTimestamp("decided_at"))), milestoneId)
                .stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(String milestoneId, FundingCure cure) {
        jdbc.update("""
                INSERT INTO milestone_funding_cure (milestone_id, deadline, paused_at, decided_at)
                VALUES (?, ?, ?, ?) AS incoming
                ON DUPLICATE KEY UPDATE deadline = incoming.deadline,
                   paused_at = incoming.paused_at, decided_at = incoming.decided_at
                """, milestoneId, Timestamp.from(cure.deadline()), timestamp(cure.pausedAt()), timestamp(cure.decidedAt()));
    }

    @Override
    public List<Candidate> findDue(Instant now, int limit) {
        return jdbc.query("""
                SELECT m.contract_id, m.milestone_id
                FROM milestone_funding_cure f
                JOIN milestone m ON m.milestone_id = f.milestone_id
                JOIN contracts c ON c.contract_id = m.contract_id
                WHERE f.paused_at IS NULL AND f.decided_at IS NULL AND f.deadline <= ?
                    AND m.funding_status = 'FUNDING_FAILED' AND m.status <> 'SETTLED' AND c.status = 'ACTIVE'
                    AND c.pending_terminal_decision_id IS NULL
                ORDER BY f.deadline, m.milestone_id LIMIT ?
                """, (row, i) -> new Candidate(row.getString("contract_id"), row.getString("milestone_id")),
                Timestamp.from(now), limit);
    }

    @Override
    public FailurePage findFailures(int page, int size) {
        String from = """
                FROM milestone m
                JOIN contracts c ON c.contract_id = m.contract_id
                LEFT JOIN milestone_funding_cure f ON f.milestone_id = m.milestone_id
                WHERE m.funding_status = 'FUNDING_FAILED' AND m.status <> 'SETTLED' AND c.status = 'ACTIVE'
                """;
        Long total = jdbc.queryForObject("SELECT COUNT(*) " + from, Long.class);
        List<Failure> content = jdbc.query("""
                SELECT m.contract_id, m.milestone_id, m.milestone_index, c.buyer_org_name, c.seller_org_name,
                       m.batch_amount, m.last_funding_failure_reason, f.milestone_id AS cure_id, f.deadline,
                       f.paused_at, f.decided_at
                """ + from + """
                ORDER BY CASE WHEN f.milestone_id IS NULL THEN 2
                              WHEN f.paused_at IS NOT NULL AND f.decided_at IS NULL THEN 1 ELSE 0 END,
                         f.deadline, m.milestone_id
                LIMIT ? OFFSET ?
                """, (row, i) -> new Failure(row.getString("contract_id"), row.getString("milestone_id"),
                row.getInt("milestone_index"), row.getString("buyer_org_name"), row.getString("seller_org_name"),
                VndAmount.ofDong(row.getBigDecimal("batch_amount")), row.getString("last_funding_failure_reason"),
                row.getString("cure_id") == null ? null : new FundingCure(instant(row.getTimestamp("deadline")),
                        instant(row.getTimestamp("paused_at")), instant(row.getTimestamp("decided_at")))),
                size, (long) page * size);
        return new FailurePage(content, total == null ? 0 : total);
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
