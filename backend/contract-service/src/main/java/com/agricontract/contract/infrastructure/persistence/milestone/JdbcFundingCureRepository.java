package com.agricontract.contract.infrastructure.persistence.milestone;

import com.agricontract.contract.domain.model.milestone.FundingCure;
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
                    AND m.funding_status = 'FUNDING_FAILED' AND c.status = 'ACTIVE'
                    AND c.pending_terminal_decision_id IS NULL
                ORDER BY f.deadline, m.milestone_id LIMIT ?
                """, (row, i) -> new Candidate(row.getString("contract_id"), row.getString("milestone_id")),
                Timestamp.from(now), limit);
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
