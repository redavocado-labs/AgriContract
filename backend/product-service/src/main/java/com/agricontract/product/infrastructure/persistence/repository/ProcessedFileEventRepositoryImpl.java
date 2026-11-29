package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.repository.ProcessedFileEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ProcessedFileEventRepositoryImpl implements ProcessedFileEventRepository {

    static final String READY = "file.ready";

    private final JdbcTemplate jdbcTemplate;

    // INSERT IGNORE: a redelivery (or a concurrent one, held on the primary key until the first commits) inserts 0
    @Override
    public boolean record(UUID eventId, String eventType, String fileId, String failureReason) {
        return jdbcTemplate.update("INSERT IGNORE INTO processed_file_events (event_id, event_type, file_id, "
                + "failure_reason, processed_at) VALUES (?, ?, ?, ?, UTC_TIMESTAMP(6))", eventId.toString(), eventType,
                fileId, failureReason) == 1;
    }

    // a file is scanned once; the first recorded result wins, like PlotFile.scanned on the plot file itself
    @Override
    public Optional<RecordedScan> lockScanOf(String fileId) {
        return jdbcTemplate.query("SELECT event_type, failure_reason FROM processed_file_events WHERE file_id = ? "
                        + "ORDER BY processed_at, event_id LIMIT 1 FOR UPDATE",
                (rs, i) -> new RecordedScan(READY.equals(rs.getString(1)), rs.getString(2)), fileId)
                .stream().findFirst();
    }
}
