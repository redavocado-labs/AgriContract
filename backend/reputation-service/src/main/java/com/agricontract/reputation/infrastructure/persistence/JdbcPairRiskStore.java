package com.agricontract.reputation.infrastructure.persistence;

import com.agricontract.reputation.application.dto.Detection;
import com.agricontract.reputation.application.dto.PairId;
import com.agricontract.reputation.application.port.PairRiskStore;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcPairRiskStore implements PairRiskStore {
    private static final RowMapper<ElevatedPair> ELEVATED_PAIR = (rs, row) -> new ElevatedPair(
            new PairId(UUID.fromString(rs.getString("buyer_id")), UUID.fromString(rs.getString("seller_id"))),
            rs.getObject("first_detected_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
            rs.getObject("last_detected_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
            rs.getObject("review_due_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
            rs.getInt("contract_count"));

    private final JdbcTemplate jdbc;

    public JdbcPairRiskStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claim(Detection detection) {
        try {
            jdbc.update("""
                    INSERT INTO pair_risk_detection_receipt (event_id, buyer_id, seller_id, detected_at)
                    VALUES (?, ?, ?, ?)
                    """, detection.eventId().toString(), detection.pair().buyerId().toString(),
                    detection.pair().sellerId().toString(), utc(detection.detectedAt()));
            return true;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void elevate(Detection detection, Instant reviewDueAt) {
        var buyer = detection.pair().buyerId().toString();
        var seller = detection.pair().sellerId().toString();
        var detectedAt = utc(detection.detectedAt());
        // The upsert holds the pair's row lock until the receipt and projection commit together.
        jdbc.update("""
                INSERT INTO pair_risk_state
                    (buyer_id, seller_id, status, first_detected_at, last_detected_at, review_due_at, contract_count)
                VALUES (?, ?, 'ELEVATED_RISK', ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE buyer_id = buyer_id
                """, buyer, seller, detectedAt, detectedAt, utc(reviewDueAt), detection.contractCount());
        jdbc.update("""
                UPDATE pair_risk_state
                SET first_detected_at = IF(status = 'NORMAL', ?, first_detected_at),
                    contract_count = IF(last_detected_at <= ?, ?, contract_count),
                    review_due_at = IF(last_detected_at <= ?, ?, review_due_at),
                    last_detected_at = GREATEST(last_detected_at, ?),
                    status = 'ELEVATED_RISK'
                WHERE buyer_id = ? AND seller_id = ?
                """, detectedAt, detectedAt, detection.contractCount(), detectedAt, utc(reviewDueAt),
                detectedAt, buyer, seller);
    }

    @Override
    public List<DuePair> findDue(Instant cutoff, DuePair after, int limit) {
        String base = """
                SELECT buyer_id, seller_id, review_due_at FROM pair_risk_state
                WHERE status = 'ELEVATED_RISK' AND review_due_at <= ?
                """;
        String order = " ORDER BY review_due_at, buyer_id, seller_id LIMIT ?";
        RowMapper<DuePair> mapper = (rs, row) -> new DuePair(
                new PairId(UUID.fromString(rs.getString("buyer_id")), UUID.fromString(rs.getString("seller_id"))),
                rs.getObject("review_due_at", LocalDateTime.class).toInstant(ZoneOffset.UTC));
        if (after == null) return jdbc.query(base + order, mapper, utc(cutoff), limit);
        var due = utc(after.reviewDueAt());
        var buyer = after.pair().buyerId().toString();
        return jdbc.query(base + """
                 AND (review_due_at > ? OR (review_due_at = ? AND
                      (buyer_id > ? OR (buyer_id = ? AND seller_id > ?))))
                """ + order, mapper, utc(cutoff), due, due, buyer, buyer, after.pair().sellerId().toString(), limit);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean clearExpired(PairId pair, Instant cutoff) {
        return jdbc.update("""
                UPDATE pair_risk_state SET status = 'NORMAL'
                WHERE buyer_id = ? AND seller_id = ? AND status = 'ELEVATED_RISK' AND review_due_at <= ?
                """, pair.buyerId().toString(), pair.sellerId().toString(), utc(cutoff)) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ElevatedPair> findElevatedForUpdate(PairId pair) {
        return jdbc.query("""
                SELECT * FROM pair_risk_state
                WHERE buyer_id = ? AND seller_id = ? AND status = 'ELEVATED_RISK' FOR UPDATE
                """, ELEVATED_PAIR, pair.buyerId().toString(), pair.sellerId().toString()).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean clearByGovernance(PairId pair) {
        return jdbc.update("""
                UPDATE pair_risk_state SET status = 'NORMAL'
                WHERE buyer_id = ? AND seller_id = ? AND status = 'ELEVATED_RISK'
                """, pair.buyerId().toString(), pair.sellerId().toString()) == 1;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page listElevated(int page, int size) {
        var content = jdbc.query("""
                SELECT * FROM pair_risk_state WHERE status = 'ELEVATED_RISK'
                ORDER BY last_detected_at DESC, buyer_id, seller_id LIMIT ? OFFSET ?
                """, ELEVATED_PAIR, size, (long) page * size);
        var total = jdbc.queryForObject("SELECT COUNT(*) FROM pair_risk_state WHERE status = 'ELEVATED_RISK'", Long.class);
        return new Page(content, total);
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    }
}
