package com.agricontract.contract.infrastructure.persistence.history;

import com.agricontract.contract.application.dto.ContractReadViews.TimelineActor;
import com.agricontract.contract.application.dto.ContractReadViews.TimelineEntry;
import com.agricontract.contract.application.dto.ContractReadViews.TimelineType;
import com.agricontract.contract.application.port.ContractTimelineReader;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.VndAmount;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static com.agricontract.contract.application.dto.ContractReadViews.TimelineType.*;

/**
 * The timeline of one contract (#1052), read from the tables that already keep each moment, plus contract_moment (V42)
 * for those no table kept. Nothing is copied into a timeline table, so it cannot disagree with the records; a moment
 * from before its table existed is simply absent.
 */
@Repository
@RequiredArgsConstructor
public class JdbcContractTimelineReader implements ContractTimelineReader {
    private final JdbcTemplate jdbc;

    @Override
    public List<TimelineEntry> read(Contract contract) {
        String id = contract.getContractId().value();
        List<TimelineEntry> entries = new ArrayList<>();
        negotiation(contract, id, entries);
        activation(id, entries);
        milestones(id, entries);
        inspections(id, entries);
        decisions(contract, id, entries);
        endings(id, entries);
        offered(contract, id, entries);
        return entries;
    }

    /**
     * created_at is whole seconds, rounded, in the JVM's zone (@CreationTimestamp), so a fast first signature could
     * seem older than the offer: the offer is never shown after anything else.
     */
    private void offered(Contract contract, String id, List<TimelineEntry> entries) {
        Instant created = jdbc.queryForObject("SELECT created_at FROM contracts WHERE contract_id = ?",
                (rs, n) -> rs.getObject("created_at", LocalDateTime.class).atZone(ZoneId.systemDefault()).toInstant(),
                id);
        Instant first = entries.stream().map(TimelineEntry::at).min(Instant::compareTo).orElse(created);
        // D128: a replacement draft is offered by whoever proposed it; any other offer is the buyer's.
        TimelineActor by = !contract.isReplacementDraft() ? TimelineActor.BUYER
                : jdbc.query("SELECT proposed_by FROM contract_replacement_proposal WHERE replacement_contract_id = ?",
                        (rs, n) -> TimelineActor.valueOf(rs.getString(1)), id).stream().findFirst()
                        .orElse(TimelineActor.BUYER);
        entries.add(new TimelineEntry(created.isAfter(first) ? first : created, OFFERED, by, null, null));
    }

    private void negotiation(Contract contract, String id, List<TimelineEntry> entries) {
        jdbc.query("SELECT revised_at, revised_by FROM contract_terms_revision WHERE contract_id = ?", rs -> {
            add(entries, rs, "revised_at", TERMS_REVISED, actor(rs.getString("revised_by")), null, null);
        }, id);
        jdbc.query("SELECT signed_at, signer_role FROM signature WHERE contract_id = ?", rs -> {
            add(entries, rs, "signed_at", SIGNED, actor(rs.getString("signer_role")), null, null);
        }, id);
    }

    private void activation(String id, List<TimelineEntry> entries) {
        // The first failure and, when it failed again, the last: the row keeps no more.
        jdbc.query("SELECT deposit_lock_failed_at, last_failed_at, failure_reports FROM activation_recovery"
                + " WHERE contract_id = ?", rs -> {
            add(entries, rs, "deposit_lock_failed_at", DEPOSIT_LOCK_FAILED, TimelineActor.SYSTEM, null, null);
            if (rs.getInt("failure_reports") > 1) {
                add(entries, rs, "last_failed_at", DEPOSIT_LOCK_FAILED, TimelineActor.SYSTEM, null, null);
            }
        }, id);
        // The milestones are created in the transaction that takes escrow.deposit_locked and activates the contract.
        jdbc.query("SELECT created_at FROM milestone WHERE contract_id = ? ORDER BY milestone_index LIMIT 1", rs -> {
            add(entries, rs, "created_at", DEPOSIT_LOCKED, TimelineActor.SYSTEM, null, null);
            add(entries, rs, "created_at", ACTIVATED, TimelineActor.SYSTEM, null, null);
        }, id);
    }

    private void milestones(String id, List<TimelineEntry> entries) {
        jdbc.query("SELECT d.declared_at, m.milestone_index FROM seller_weigh_declaration d JOIN milestone m"
                + " ON m.milestone_id = d.milestone_id WHERE d.contract_id = ?", rs -> {
            add(entries, rs, "declared_at", WEIGHED, TimelineActor.SELLER, index(rs), null);
        }, id);
        jdbc.query("SELECT m.*, b.requested_by AS case_requested_by FROM milestone m LEFT JOIN breach_case b"
                + " ON b.breach_case_id = m.breach_case_id WHERE m.contract_id = ?", rs -> {
            Integer index = index(rs);
            add(entries, rs, "funding_locked_at", MILESTONE_FUNDED, TimelineActor.SYSTEM, index,
                    rs.getBigDecimal("batch_amount"));
            add(entries, rs, "buyer_received_at", RECEIVED, TimelineActor.BUYER, index, null);
            // D77: a dispute the mandatory inspection opened has no flag of the buyer and no answer of the seller.
            if (!"SYSTEM".equals(rs.getString("case_requested_by"))) {
                add(entries, rs, "flagged_at", FLAGGED, TimelineActor.BUYER, index, null);
                add(entries, rs, "contested_at", RESPONDED, actor(rs.getString("contested_by")), index, null);
            }
            String path = rs.getString("settlement_path");
            if ("CLEAN_CONFIRMED".equals(path) || "CLEAN_AUTO_CONFIRMED".equals(path)) {
                add(entries, rs, "settled_at", CONFIRMED, "CLEAN_CONFIRMED".equals(path) ? TimelineActor.BUYER
                        : TimelineActor.SYSTEM, index, null);
            }
            add(entries, rs, "settled_at", SETTLED, TimelineActor.SYSTEM, index, rs.getBigDecimal("seller_amount"));
        }, id);
    }

    private void inspections(String id, List<TimelineEntry> entries) {
        jdbc.query("SELECT a.assigned_at, m.milestone_index FROM level1_5_assignment a JOIN milestone m"
                + " ON m.milestone_id = a.milestone_id WHERE m.contract_id = ?", rs -> {
            add(entries, rs, "assigned_at", INSPECTION_ASSIGNED, TimelineActor.SYSTEM, index(rs), null);
        }, id);
        jdbc.query("SELECT r.confirmed_at, m.milestone_index FROM inspection_report r JOIN milestone m"
                + " ON m.milestone_id = r.milestone_id WHERE r.contract_id = ?", rs -> {
            add(entries, rs, "confirmed_at", REPORT_CONFIRMED, TimelineActor.INSPECTOR, index(rs), null);
        }, id);
    }

    private void decisions(Contract contract, String id, List<TimelineEntry> entries) {
        jdbc.query("SELECT b.*, m.milestone_index FROM breach_case b LEFT JOIN milestone m"
                + " ON m.milestone_id = b.milestone_id WHERE b.contract_id = ?", rs -> {
            if (!"FORCE_MAJEURE".equals(rs.getString("breach_reason_code"))) {
                add(entries, rs, "resolved_at", DECIDED, decider(contract, rs), index(rs), null);
            }
            add(entries, rs, "contested_at", CONTESTED,
                    party(contract, rs.getString("contested_by_actor_id")), index(rs), null);
        }, id);
        // D85: the decision a contest's second report replaced; the case keeps only the one in force.
        jdbc.query("SELECT r.created_at, r.decision_source, m.milestone_index FROM remedy_decision r JOIN milestone m"
                + " ON m.milestone_id = r.milestone_id WHERE r.contract_id = ? AND r.status = 'SUPERSEDED'", rs -> {
            add(entries, rs, "created_at", DECIDED, "SYSTEM".equals(rs.getString("decision_source"))
                    ? TimelineActor.SYSTEM : TimelineActor.ARBITRATOR, index(rs), null);
        }, id);
        jdbc.query("SELECT r.finalized_at, m.milestone_index FROM remedy_decision r JOIN milestone m"
                + " ON m.milestone_id = r.milestone_id WHERE r.contract_id = ? AND r.breach_case_id IS NOT NULL",
                rs -> {
            add(entries, rs, "finalized_at", FINALIZED, TimelineActor.SYSTEM, index(rs), null);
        }, id);
        jdbc.query("SELECT claimed_at, milestone_index FROM force_majeure_claim WHERE contract_id = ?", rs -> {
            add(entries, rs, "claimed_at", FORCE_MAJEURE_CLAIMED, TimelineActor.SELLER, index(rs), null);
        }, id);
        jdbc.query("SELECT d.decided_at, c.milestone_index FROM force_majeure_decision d JOIN force_majeure_claim c"
                + " ON c.force_majeure_claim_id = d.force_majeure_claim_id WHERE c.contract_id = ?", rs -> {
            add(entries, rs, "decided_at", FORCE_MAJEURE_DECIDED, TimelineActor.ARBITRATOR, index(rs), null);
        }, id);
    }

    private void endings(String id, List<TimelineEntry> entries) {
        jdbc.query("SELECT proposed_at, proposed_by FROM mutual_termination_proposal WHERE contract_id = ?", rs -> {
            add(entries, rs, "proposed_at", TERMINATION_PROPOSED, actor(rs.getString("proposed_by")), null, null);
        }, id);
        jdbc.query("SELECT proposed_at, proposed_by FROM contract_replacement_proposal WHERE contract_id = ?", rs -> {
            add(entries, rs, "proposed_at", REPLACEMENT_PROPOSED, actor(rs.getString("proposed_by")), null, null);
        }, id);
        jdbc.query("SELECT occurred_at, moment_type, actor, milestone_index, amount FROM contract_moment"
                + " WHERE contract_id = ?", rs -> {
            add(entries, rs, "occurred_at", TimelineType.valueOf(rs.getString("moment_type")),
                    actor(rs.getString("actor")), index(rs), rs.getBigDecimal("amount"));
        }, id);
        jdbc.query("SELECT settled_at FROM contracts WHERE contract_id = ?", rs -> {
            add(entries, rs, "settled_at", SETTLED, TimelineActor.SYSTEM, null, null);
        }, id);
    }

    /** Who decided: the system, the party that ended the dispute by agreement (D92), else the ARBITRATOR. */
    private static TimelineActor decider(Contract contract, ResultSet rs) throws SQLException {
        String source = rs.getString("decision_source");
        if ("SYSTEM".equals(source)) {
            return TimelineActor.SYSTEM;
        }
        return "MUTUAL".equals(source) ? party(contract, rs.getString("resolved_by_actor_id"))
                : TimelineActor.ARBITRATOR;
    }

    private static TimelineActor party(Contract contract, String actorId) {
        SignerRole role = actorId == null ? null : contract.roleOf(actorId).orElse(null);
        return TimelineActor.of(role);
    }

    private static TimelineActor actor(String role) {
        return role == null ? TimelineActor.SYSTEM : TimelineActor.valueOf(role);
    }

    private static Integer index(ResultSet rs) throws SQLException {
        return rs.getObject("milestone_index", Integer.class);
    }

    /** Nothing when the time is null: it has not happened. */
    private static void add(List<TimelineEntry> entries, ResultSet rs, String timeColumn, TimelineType type,
                            TimelineActor actor, Integer milestoneIndex, BigDecimal amount) throws SQLException {
        Timestamp at = rs.getTimestamp(timeColumn);
        if (at != null) {
            entries.add(new TimelineEntry(at.toInstant(), type, actor, milestoneIndex,
                    amount == null ? null : new VndAmount(amount)));
        }
    }
}
