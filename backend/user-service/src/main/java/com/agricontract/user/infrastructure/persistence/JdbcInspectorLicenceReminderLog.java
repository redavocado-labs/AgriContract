package com.agricontract.user.infrastructure.persistence;

import com.agricontract.user.application.port.InspectorLicenceReminderLog;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;

// Insert-first on inspector_licence_reminder (V14): the primary key (inspector, expiry, stage) makes a rerun a no-op.
@Component
@RequiredArgsConstructor
public class JdbcInspectorLicenceReminderLog implements InspectorLicenceReminderLog {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean record(String inspectorUserId, Instant expiresAt, LicenceReminderStage stage, Instant sentAt) {
        try {
            jdbc.update("INSERT INTO inspector_licence_reminder (inspector_user_id, expires_at, stage, sent_at)"
                            + " VALUES (?, ?, ?, ?)", inspectorUserId, Timestamp.from(expiresAt), stage.name(),
                    Timestamp.from(sentAt));
            return true;
        } catch (DuplicateKeyException alreadySent) {
            return false;
        }
    }
}
