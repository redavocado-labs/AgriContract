package com.agricontract.contract.infrastructure.persistence.history;

import com.agricontract.contract.domain.repository.ContactAccessLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;

/** contact_access_log (V42). */
@Repository
@RequiredArgsConstructor
public class JdbcContactAccessLogRepository implements ContactAccessLogRepository {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String contractId, String readerUserId, String subjectUserId, Instant readAt) {
        jdbc.update("INSERT INTO contact_access_log (contract_id, reader_user_id, subject_user_id, read_at)"
                + " VALUES (?, ?, ?, ?)", contractId, readerUserId, subjectUserId, Timestamp.from(readAt));
    }
}
