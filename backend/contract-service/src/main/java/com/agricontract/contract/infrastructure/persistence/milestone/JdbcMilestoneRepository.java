package com.agricontract.contract.infrastructure.persistence.milestone;

import com.agricontract.contract.domain.model.milestone.BuyerReceipt;
import com.agricontract.contract.domain.model.milestone.ContestedBy;
import com.agricontract.contract.domain.model.milestone.FlagIssueType;
import com.agricontract.contract.domain.model.milestone.MilestoneFlag;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneSettlement;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.milestone.SettlementPath;
import com.agricontract.contract.domain.model.milestone.SellerWeighing;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/** milestone (V16, V17 seller declaration, V18 buyer receipt, V19 settlement, V20 flag). Inserted once per contract on activation; later changes update one row under its lock. */
@Repository
@RequiredArgsConstructor
public class JdbcMilestoneRepository implements MilestoneRepository {

    private static final RowMapper<Milestone> ROW = (rs, n) -> Milestone.reconstitute(
            rs.getString("milestone_id"),
            rs.getString("contract_id"),
            rs.getInt("milestone_index"),
            rs.getBigDecimal("committed_quantity").stripTrailingZeros(),
            rs.getObject("expected_delivery_date", LocalDate.class),
            rs.getInt("grace_days"),
            rs.getObject("funding_scheduled_date", LocalDate.class),
            MilestoneStatus.valueOf(rs.getString("status")),
            FundingStatus.valueOf(rs.getString("funding_status")),
            money(rs.getBigDecimal("effective_unit_price")),
            money(rs.getBigDecimal("batch_amount")),
            instant(rs.getTimestamp("funding_requested_at")),
            instant(rs.getTimestamp("funding_locked_at")),
            rs.getInt("funding_delay_business_days"),
            rs.getString("last_funding_failure_reason"),
            sellerWeighing(rs),
            buyerReceipt(rs),
            settlement(rs),
            flag(rs)).withForceMajeureState(rs.getInt("force_majeure_delay_business_days"),
            rs.getBigDecimal("force_majeure_committed_quantity"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insertAll(List<Milestone> milestones) {
        Timestamp now = Timestamp.from(Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
        for (Milestone m : milestones) {
            jdbc.update("INSERT INTO milestone (milestone_id, contract_id, milestone_index, committed_quantity,"
                            + " expected_delivery_date, grace_days, funding_scheduled_date, status, funding_status,"
                            + " effective_unit_price, batch_amount, funding_requested_at, funding_locked_at,"
                            + " funding_delay_business_days, last_funding_failure_reason, created_at)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    m.milestoneId(), m.contractId(), m.milestoneIndex(), m.committedQuantity(),
                    m.expectedDeliveryDate(), m.graceDays(), m.fundingScheduledDate(),
                    m.status().name(), m.fundingStatus().name(), value(m.effectiveUnitPrice()),
                    value(m.batchAmount()), timestamp(m.fundingRequestedAt()), timestamp(m.fundingLockedAt()),
                    m.fundingDelayBusinessDays(), m.lastFundingFailureReason(), now);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(Milestone m) {
        SellerWeighing w = m.sellerWeighing();
        BuyerReceipt r = m.buyerReceipt();
        MilestoneSettlement s = m.settlement();
        MilestoneFlag f = m.flag();
        int updated = jdbc.update("UPDATE milestone SET status = ?, funding_status = ?, effective_unit_price = ?,"
                        + " batch_amount = ?, funding_requested_at = ?, funding_locked_at = ?,"
                        + " funding_delay_business_days = ?, last_funding_failure_reason = ?,"
                        + " seller_declared_weight = ?, seller_evidence_file_id = ?,"
                        + " seller_delivery_certificate_file_id = ?, seller_first_declared_at = ?,"
                        + " seller_declaration_count = ?, buyer_received_weight = ?, buyer_evidence_file_id = ?,"
                        + " buyer_certificate_file_id = ?, buyer_received_at = ?, settlement_path = ?,"
                        + " billable_quantity_kg = ?, seller_amount = ?, buyer_refund_amount = ?, settled_at = ?,"
                        + " flag_issue_type = ?, flagged_at = ?, contested_at = ?, contested_by = ?,"
                        + " breach_case_id = ?, flag_note = ?, flag_response_note = ?,"
                        + " force_majeure_delay_business_days = ?,"
                        + " force_majeure_committed_quantity = ? WHERE milestone_id = ?",
                m.status().name(), m.fundingStatus().name(), value(m.effectiveUnitPrice()), value(m.batchAmount()),
                timestamp(m.fundingRequestedAt()), timestamp(m.fundingLockedAt()), m.fundingDelayBusinessDays(),
                m.lastFundingFailureReason(), w == null ? null : w.declaredWeight(),
                w == null ? null : w.evidenceFileId(), w == null ? null : w.deliveryCertificateFileId(),
                w == null ? null : timestamp(w.firstDeclaredAt()), w == null ? 0 : w.declarationCount(),
                r == null ? null : r.receivedWeight(), r == null ? null : r.evidenceFileId(),
                r == null ? null : r.certificateFileId(), r == null ? null : timestamp(r.receivedAt()),
                s == null ? null : s.path().name(), s == null ? null : s.billableQuantityKg(),
                s == null ? null : value(s.sellerAmount()), s == null ? null : value(s.buyerRefundAmount()),
                s == null ? null : timestamp(s.settledAt()), f == null ? null : f.issueType().name(),
                f == null ? null : timestamp(f.flaggedAt()), f == null ? null : timestamp(f.contestedAt()),
                f == null || f.contestedBy() == null ? null : f.contestedBy().name(),
                f == null ? null : f.breachCaseId(), f == null ? null : f.note(),
                f == null ? null : f.responseNote(), m.forceMajeureDelayBusinessDays(),
                m.forceMajeureCommittedQuantity(), m.milestoneId());
        if (updated != 1) {
            throw new IllegalStateException("Milestone " + m.milestoneId() + " does not exist");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Milestone> findByIdForUpdate(String milestoneId) {
        return jdbc.query("SELECT * FROM milestone WHERE milestone_id = ? FOR UPDATE", ROW, milestoneId).stream()
                .findFirst();
    }

    @Override
    public Optional<Milestone> findById(String milestoneId) {
        return jdbc.query("SELECT * FROM milestone WHERE milestone_id = ?", ROW, milestoneId).stream().findFirst();
    }

    @Override
    public List<Milestone> findByContractId(String contractId) {
        return jdbc.query("SELECT * FROM milestone WHERE contract_id = ? ORDER BY milestone_index", ROW, contractId);
    }

    @Override
    public Optional<String> findContractIdOf(String milestoneId) {
        return jdbc.queryForList("SELECT contract_id FROM milestone WHERE milestone_id = ?", String.class, milestoneId)
                .stream().findFirst();
    }

    @Override
    public List<String> findIdsDueForFunding(LocalDate today, int limit) {
        return jdbc.queryForList("SELECT m.milestone_id FROM milestone m JOIN contracts c ON c.contract_id ="
                        + " m.contract_id WHERE m.funding_status = 'NOT_REQUESTED' AND m.status <> 'SETTLED'"
                        + " AND m.funding_scheduled_date <= ?"
                        + " AND c.status = 'ACTIVE' AND c.pending_terminal_decision_id IS NULL ORDER BY m.funding_scheduled_date, m.contract_id,"
                        + " m.milestone_index LIMIT ?",
                String.class, today, limit);
    }

    @Override
    public List<String> findIdsBuyerReceivedOfActiveContracts(String afterMilestoneId, int limit) {
        return jdbc.queryForList("SELECT m.milestone_id FROM milestone m JOIN contracts c ON c.contract_id ="
                        + " m.contract_id WHERE m.status = 'BUYER_RECEIVED' AND c.status = 'ACTIVE'"
                        + " AND m.milestone_id > ? ORDER BY m.milestone_id LIMIT ?",
                String.class, afterMilestoneId, limit);
    }

    @Override
    public List<String> findIdsAwaitingSellerResponseOfActiveContracts(int limit) {
        return jdbc.queryForList("SELECT m.milestone_id FROM milestone m JOIN contracts c ON c.contract_id ="
                        + " m.contract_id WHERE m.status = 'AWAITING_SELLER_RESPONSE' AND c.status = 'ACTIVE'"
                        + " ORDER BY m.flagged_at, m.milestone_id LIMIT ?",
                String.class, limit);
    }

    @Override
    public List<String> findIdsWeighedNotReceiveRemindedOfActiveContracts(int limit) {
        return jdbc.queryForList("SELECT m.milestone_id FROM milestone m JOIN contracts c ON c.contract_id ="
                        + " m.contract_id WHERE m.status = 'SELLER_WEIGHED' AND m.buyer_receive_reminded_at IS NULL"
                        + " AND c.status = 'ACTIVE' ORDER BY m.seller_first_declared_at, m.milestone_id LIMIT ?",
                String.class, limit);
    }

    @Override
    public List<String> findIdsNotFundingRemindedOfActiveContracts(LocalDate scheduledUpTo, int limit) {
        return jdbc.queryForList("SELECT m.milestone_id FROM milestone m JOIN contracts c ON c.contract_id ="
                        + " m.contract_id WHERE m.funding_status = 'NOT_REQUESTED' AND m.status <> 'SETTLED'"
                        + " AND m.funding_reminded_at IS NULL"
                        + " AND m.funding_scheduled_date <= ? AND c.status = 'ACTIVE' AND c.pending_terminal_decision_id IS NULL ORDER BY m.funding_scheduled_date,"
                        + " m.milestone_id LIMIT ?",
                String.class, scheduledUpTo, limit);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claimBuyerReceiveReminder(String milestoneId, java.time.Instant at) {
        return jdbc.update("UPDATE milestone SET buyer_receive_reminded_at = ? WHERE milestone_id = ?"
                + " AND buyer_receive_reminded_at IS NULL", java.sql.Timestamp.from(at), milestoneId) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claimFundingReminder(String milestoneId, java.time.Instant at) {
        return jdbc.update("UPDATE milestone SET funding_reminded_at = ? WHERE milestone_id = ?"
                + " AND funding_reminded_at IS NULL", java.sql.Timestamp.from(at), milestoneId) == 1;
    }

    private static MilestoneFlag flag(ResultSet rs) throws SQLException {
        String issueType = rs.getString("flag_issue_type");
        if (issueType == null) {
            return null;
        }
        String contestedBy = rs.getString("contested_by");
        return new MilestoneFlag(FlagIssueType.valueOf(issueType), instant(rs.getTimestamp("flagged_at")),
                instant(rs.getTimestamp("contested_at")), contestedBy == null ? null : ContestedBy.valueOf(contestedBy),
                rs.getString("breach_case_id"), rs.getString("flag_note"), rs.getString("flag_response_note"));
    }

    private static MilestoneSettlement settlement(ResultSet rs) throws SQLException {
        String path = rs.getString("settlement_path");
        if (path == null) {
            return null;
        }
        return new MilestoneSettlement(SettlementPath.valueOf(path),
                rs.getBigDecimal("billable_quantity_kg").stripTrailingZeros(),
                money(rs.getBigDecimal("seller_amount")), money(rs.getBigDecimal("buyer_refund_amount")),
                instant(rs.getTimestamp("settled_at")));
    }

    private static SellerWeighing sellerWeighing(ResultSet rs) throws SQLException {
        if (rs.getInt("seller_declaration_count") == 0) {
            return null;
        }
        return new SellerWeighing(rs.getBigDecimal("seller_declared_weight").stripTrailingZeros(),
                rs.getString("seller_evidence_file_id"), rs.getString("seller_delivery_certificate_file_id"),
                instant(rs.getTimestamp("seller_first_declared_at")), rs.getInt("seller_declaration_count"));
    }

    private static BuyerReceipt buyerReceipt(ResultSet rs) throws SQLException {
        BigDecimal weight = rs.getBigDecimal("buyer_received_weight");
        if (weight == null) {
            return null;
        }
        return new BuyerReceipt(weight.stripTrailingZeros(), rs.getString("buyer_evidence_file_id"),
                rs.getString("buyer_certificate_file_id"), instant(rs.getTimestamp("buyer_received_at")));
    }

    private static VndAmount money(BigDecimal value) {
        return value == null ? null : new VndAmount(value);
    }

    private static BigDecimal value(VndAmount amount) {
        return amount == null ? null : amount.value();
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
