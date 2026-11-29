package com.agricontract.contract.infrastructure.persistence.forcemajeure;

import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecision;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecisionRecord;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** force_majeure_claim and force_majeure_decision (V35, D127). */
@Repository
@RequiredArgsConstructor
public class JdbcForceMajeureClaimRepository implements ForceMajeureClaimRepository {
    private static final RowMapper<ForceMajeureClaim> ROW = (rs, n) -> {
        String decision = rs.getString("decision");
        return new ForceMajeureClaim(rs.getString("force_majeure_claim_id"), rs.getString("contract_id"),
                rs.getString("milestone_id"), rs.getInt("milestone_index"), rs.getInt("claim_number"),
                rs.getObject("event_known_on", LocalDate.class), rs.getObject("report_deadline", LocalDate.class),
                rs.getBoolean("late"), rs.getString("late_reason"),
                rs.getBigDecimal("remaining_quantity_kg").stripTrailingZeros(),
                rs.getBigDecimal("committed_quantity").stripTrailingZeros(),
                MilestoneStatus.valueOf(rs.getString("previous_status")), rs.getString("held_breach_case_id"),
                rs.getTimestamp("claimed_at").toInstant(),
                decision == null ? null : ForceMajeureDecision.valueOf(decision), instant(rs.getTimestamp("final_at")),
                instant(rs.getTimestamp("applied_at")));
    };

    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(ForceMajeureClaim c) {
        jdbc.update("INSERT INTO force_majeure_claim (force_majeure_claim_id, contract_id, milestone_id,"
                        + " milestone_index, claim_number, event_known_on, report_deadline, late, late_reason,"
                        + " remaining_quantity_kg, committed_quantity, previous_status, held_breach_case_id, claimed_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                c.forceMajeureClaimId(), c.contractId(), c.milestoneId(), c.milestoneIndex(), c.claimNumber(),
                c.eventKnownOn(), c.reportDeadline(), c.late(), c.lateReason(), c.remainingQuantityKg(),
                c.committedQuantity(), c.previousStatus().name(), c.heldBreachCaseId(),
                Timestamp.from(c.claimedAt()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(ForceMajeureClaim c) {
        int updated = jdbc.update("UPDATE force_majeure_claim SET decision = ?, final_at = ?, applied_at = ?"
                        + " WHERE force_majeure_claim_id = ?",
                c.decision() == null ? null : c.decision().name(), timestamp(c.finalAt()),
                timestamp(c.appliedAt()), c.forceMajeureClaimId());
        if (updated != 1) {
            throw new IllegalStateException("Force majeure claim " + c.forceMajeureClaimId() + " does not exist");
        }
    }

    @Override
    public Optional<ForceMajeureClaim> findById(String id) {
        return jdbc.query("SELECT * FROM force_majeure_claim WHERE force_majeure_claim_id = ?", ROW, id).stream()
                .findFirst();
    }

    @Override
    public List<ForceMajeureClaim> findByMilestoneId(String milestoneId) {
        return jdbc.query("SELECT * FROM force_majeure_claim WHERE milestone_id = ? ORDER BY claim_number", ROW,
                milestoneId);
    }

    @Override
    public Optional<ForceMajeureClaim> findHolding(String breachCaseId) {
        return jdbc.query("SELECT * FROM force_majeure_claim WHERE held_breach_case_id = ? AND applied_at IS NULL",
                ROW, breachCaseId).stream().findFirst();
    }

    @Override
    public List<String> findIdsFinalNotApplied(int limit) {
        return jdbc.queryForList("SELECT force_majeure_claim_id FROM force_majeure_claim WHERE final_at IS NOT NULL"
                + " AND applied_at IS NULL ORDER BY final_at, force_majeure_claim_id LIMIT ?", String.class, limit);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void appendDecision(ForceMajeureDecisionRecord d) {
        jdbc.update("INSERT INTO force_majeure_decision (decision_id, force_majeure_claim_id, decision_number,"
                        + " decision, arbitrator_id, statement_code, statement_version, statement_hash,"
                        + " presented_content_hash, decided_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                d.decisionId(), d.forceMajeureClaimId(), d.decisionNumber(), d.decision().name(), d.arbitratorId(),
                d.statementCode(), d.statementVersion(), d.statementHash(), d.presentedContentHash(),
                Timestamp.from(d.decidedAt()));
    }

    @Override
    public int countDecisions(String forceMajeureClaimId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM force_majeure_decision WHERE force_majeure_claim_id = ?",
                Integer.class, forceMajeureClaimId);
        return n == null ? 0 : n;
    }

    @Override
    public Page findOpenPage(int page, int size) {
        String from = " FROM force_majeure_claim f JOIN breach_case b ON b.breach_case_id = f.force_majeure_claim_id"
                + " WHERE b.status IN ('REPORTED', 'UNDER_REVIEW')";
        Long total = jdbc.queryForObject("SELECT COUNT(*)" + from, Long.class);
        List<ForceMajeureClaim> content = jdbc.query("SELECT f.*" + from
                + " ORDER BY f.claimed_at, f.force_majeure_claim_id LIMIT ? OFFSET ?", ROW, size, (long) page * size);
        return new Page(content, total == null ? 0 : total);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static Timestamp timestamp(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }
}
