package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.application.port.SuspiciousReportRepository;
import com.agricontract.bank.domain.model.SuspiciousTransactionReport;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Repository
@RequiredArgsConstructor
public class JdbcSuspiciousReportRepository implements SuspiciousReportRepository {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String INSERT = """
            INSERT INTO suspicious_transaction_report
                (report_id, source_event_id, buyer_id, seller_id, contract_ids, near_threshold_count,
                 window_start, window_end, detected_at, report_hash, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbc;

    @Override
    public Optional<String> append(SuspiciousTransactionReport report) {
        String hash = hash(report);
        try {
            jdbc.update(INSERT, report.reportId(), report.sourceEventId(), report.buyerId(), report.sellerId(),
                    json(report.contractIds()), report.nearThresholdCount(),
                    LocalDateTime.ofInstant(report.windowStart(), ZoneOffset.UTC),
                    LocalDateTime.ofInstant(report.windowEnd(), ZoneOffset.UTC),
                    LocalDateTime.ofInstant(report.detectedAt(), ZoneOffset.UTC), hash,
                    LocalDateTime.ofInstant(report.createdAt(), ZoneOffset.UTC));
        } catch (DuplicateKeyException e) {
            // These two unique constraints also arbitrate concurrent deliveries using plain INSERT privileges.
            String message = e.getMostSpecificCause().getMessage();
            if (message != null && (message.contains("uk_str_source_event")
                    || message.contains("uk_str_pair_window_end"))) {
                return Optional.empty();
            }
            throw e;
        }
        return Optional.of(hash);
    }

    private static String hash(SuspiciousTransactionReport report) {
        // SHA-256 of compact UTF-8 JSON with lexicographic keys: buyerId, contractIds, createdAt, detectedAt,
        // nearThresholdCount, reportId, sellerId, sourceEventId, windowEnd, windowStart. UUIDs are lowercase
        // strings, contractIds are lexicographically sorted, timestamps are UTC Instant.toString() at stored
        // microsecond precision and nearThresholdCount is a JSON integer. reportHash itself is excluded.
        var fields = new TreeMap<>(Map.of(
                "buyerId", report.buyerId(),
                "contractIds", report.contractIds(),
                "createdAt", report.createdAt().toString(),
                "detectedAt", report.detectedAt().toString(),
                "nearThresholdCount", report.nearThresholdCount(),
                "reportId", report.reportId(),
                "sellerId", report.sellerId(),
                "sourceEventId", report.sourceEventId(),
                "windowEnd", report.windowEnd().toString(),
                "windowStart", report.windowStart().toString()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(json(fields).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize suspicious transaction report", e);
        }
    }
}
