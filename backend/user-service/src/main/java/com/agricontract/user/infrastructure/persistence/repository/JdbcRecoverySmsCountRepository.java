package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.repository.RecoverySmsCountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class JdbcRecoverySmsCountRepository implements RecoverySmsCountRepository {
    private final JdbcTemplate jdbc;

    // The day goes in as text: a java.sql.Date would shift with the time zone of the JVM.
    @Override
    public int add(Scope scope, String subject, LocalDate day) {
        jdbc.update("INSERT INTO recovery_sms_count (scope, subject, sent_on, sent) VALUES (?, ?, ?, 1)"
                + " ON DUPLICATE KEY UPDATE sent = sent + 1", scope.name(), subject, day.toString());
        Integer sent = jdbc.queryForObject("SELECT sent FROM recovery_sms_count WHERE scope = ? AND subject = ?"
                + " AND sent_on = ?", Integer.class, scope.name(), subject, day.toString());
        return sent == null ? 0 : sent;
    }

    @Override
    public void subtract(Scope scope, String subject, LocalDate day) {
        jdbc.update("UPDATE recovery_sms_count SET sent = sent - 1 WHERE scope = ? AND subject = ? AND sent_on = ?"
                + " AND sent > 0", scope.name(), subject, day.toString());
    }

    @Override
    public int deleteBefore(LocalDate day) {
        return jdbc.update("DELETE FROM recovery_sms_count WHERE sent_on < ?", day.toString());
    }
}
