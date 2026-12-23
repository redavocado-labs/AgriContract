package com.agricontract.escrow.infrastructure.persistence;

import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.model.EscrowPosition.FundType;
import com.agricontract.escrow.domain.model.EscrowPosition.LockState;
import com.agricontract.escrow.domain.model.EscrowPosition.Payout;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;
import com.agricontract.escrow.domain.repository.EscrowPositionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class JdbcEscrowPositionRepository implements EscrowPositionRepository {

    private static final String ONE_CONTRACT = "contract_id = ?";
    private static final String OF_PARTICIPANT =
            "contract_id IN (SELECT contract_id FROM escrow_contract WHERE buyer_id = ? OR seller_id = ?)";

    /** Every lock. A deposit returned on cancel (D41) has no leg of its own: it is a payout to its owner. */
    private static final String LOCKS = """
            SELECT contract_id, CONCAT(leg, '_DEPOSIT') AS fund_type, NULL AS milestone_id, NULL AS milestone_index,
                   user_id AS owner_id, amount, status, next_attempt_at, NULL AS locked_at, last_failure_reason,
                   updated_at
            FROM deposit_leg WHERE %1$s
            UNION ALL
            SELECT contract_id, 'MILESTONE_PAYMENT', milestone_id, milestone_index, buyer_id, batch_amount, status,
                   next_attempt_at, locked_at, last_failure_reason, updated_at
            FROM escrow_milestone WHERE %1$s
            ORDER BY contract_id, milestone_index, fund_type
            """;
    /** Everything sent to the bank to move money out of a lock; a leg changes no more once COMPLETED. */
    private static final String PAYOUTS = """
            SELECT contract_id, fund_type, milestone_id, user_id, amount, status, last_failure_reason AS reason,
                   updated_at
            FROM settlement_leg WHERE %1$s
            UNION ALL
            SELECT contract_id, fund_type, milestone_id, user_id, amount, status, failure_reason, updated_at
            FROM remedy_leg WHERE %1$s
            ORDER BY updated_at
            """;
    private static final Map<FailedMoneyLeg.Kind, String> FAILED = Map.of(
            FailedMoneyLeg.Kind.DEPOSIT_LOCK, """
                    SELECT 'DEPOSIT_LOCK' AS kind, leg_id, contract_id, NULL AS milestone_id, amount,
                           last_failure_reason AS reason, failed_attempts AS attempts, next_attempt_at, updated_at
                    FROM deposit_leg WHERE status = 'FAILED'
                    """,
            FailedMoneyLeg.Kind.REMEDY_LEG, """
                    SELECT 'REMEDY_LEG' AS kind, remedy_leg_id AS leg_id, contract_id, milestone_id, amount,
                           failure_reason AS reason, attempts, next_attempt_at, updated_at
                    FROM remedy_leg WHERE status = 'FAILED'
                    """,
            FailedMoneyLeg.Kind.SETTLEMENT_LEG, """
                    SELECT 'SETTLEMENT_LEG' AS kind, leg_id, contract_id, milestone_id, amount,
                           last_failure_reason AS reason, failed_attempts AS attempts, next_attempt_at, updated_at
                    FROM settlement_leg WHERE status = 'FAILED'
                    """);

    private final JdbcTemplate jdbc;

    private record Key(String contractId, String fundType, String milestoneId) {
        static Key of(ResultSet rs) throws SQLException {
            return new Key(rs.getString("contract_id"), rs.getString("fund_type"), rs.getString("milestone_id"));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<EscrowPosition> findByContract(String contractId) {
        return positions(ONE_CONTRACT, contractId, contractId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EscrowPosition> findByParticipant(String userId) {
        return positions(OF_PARTICIPANT, userId, userId, userId, userId);
    }

    /** Both reads take the filter twice; one read-only transaction, so they see the same moment. */
    private List<EscrowPosition> positions(String filter, Object... args) {
        Map<Key, List<Payout>> payouts = new HashMap<>();
        jdbc.query(PAYOUTS.formatted(filter), rs -> {
            boolean completed = "COMPLETED".equals(rs.getString("status"));
            payouts.computeIfAbsent(Key.of(rs), key -> new ArrayList<>()).add(new Payout(rs.getString("user_id"),
                    rs.getBigDecimal("amount"), completed ? instant(rs, "updated_at") : null,
                    completed ? null : rs.getString("reason")));
        }, args);
        return jdbc.query(LOCKS.formatted(filter), (rs, n) -> {
            Key key = Key.of(rs);
            List<Payout> out = new ArrayList<>(payouts.getOrDefault(key, List.of()));
            String status = rs.getString("status");
            if (status.startsWith("RETURN")) {
                boolean returned = "RETURNED".equals(status);
                out.add(new Payout(rs.getString("owner_id"), rs.getBigDecimal("amount"),
                        returned ? instant(rs, "updated_at") : null,
                        returned ? null : rs.getString("last_failure_reason")));
            }
            int index = rs.getInt("milestone_index");
            return new EscrowPosition(key.contractId(), FundType.valueOf(key.fundType()), key.milestoneId(),
                    key.milestoneId() == null ? null : index, rs.getString("owner_id"), rs.getBigDecimal("amount"),
                    lockState(status, rs.getTimestamp("next_attempt_at") != null), instant(rs, "locked_at"),
                    rs.getString("last_failure_reason"), out);
        }, args);
    }

    /** status: a DepositLegStatus or an EscrowMilestoneStatus; the two do not overlap in meaning. */
    private static LockState lockState(String status, boolean retryScheduled) {
        return switch (status) {
            case "REQUESTED", "CANCEL_PENDING", "FUNDING_PENDING" -> LockState.PENDING;
            case "FAILED" -> retryScheduled ? LockState.PENDING : LockState.FAILED;
            case "FUNDING_FAILED" -> LockState.FAILED;
            case "CANCELLED" -> LockState.NEVER;
            case "LOCKED", "RETURN_REQUESTED", "RETURN_FAILED", "RETURNED", "SETTLING", "SETTLED" -> LockState.HELD;
            default -> throw new IllegalStateException("unknown leg status " + status);
        };
    }

    @Override
    public List<FailedMoneyLeg> findFailed(FailedMoneyLeg.Kind kind, int offset, int limit) {
        return jdbc.query("SELECT * FROM (" + failed(kind) + ") f ORDER BY updated_at, leg_id LIMIT ? OFFSET ?",
                (rs, n) -> new FailedMoneyLeg(FailedMoneyLeg.Kind.valueOf(rs.getString("kind")),
                        rs.getString("contract_id"), rs.getString("milestone_id"), rs.getBigDecimal("amount"),
                        rs.getString("reason"), rs.getInt("attempts"), instant(rs, "next_attempt_at")),
                limit, offset);
    }

    @Override
    public long countFailed(FailedMoneyLeg.Kind kind) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM (" + failed(kind) + ") f", Long.class);
    }

    private static String failed(FailedMoneyLeg.Kind kind) {
        return kind == null ? String.join(" UNION ALL ", FAILED.values()) : FAILED.get(kind);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
