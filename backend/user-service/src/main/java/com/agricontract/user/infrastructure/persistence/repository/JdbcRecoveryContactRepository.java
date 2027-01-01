package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.RecoveryContactTicket;
import com.agricontract.user.domain.repository.RecoveryContactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class JdbcRecoveryContactRepository implements RecoveryContactRepository {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(RecoveryContactTicket t) {
        jdbc.update("INSERT INTO recovery_contact_ticket (ticket_id, new_email, new_phone, email_code_hash,"
                        + " phone_code_hash, sent_at, expires_at, attempts_left) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                t.getTicketId(), t.getNewEmail(), t.getNewPhone(), t.getEmailCodeHash(), t.getPhoneCodeHash(),
                Timestamp.from(t.getSentAt()), Timestamp.from(t.getExpiresAt()), t.getAttemptsLeft());
    }

    @Override
    public Optional<Instant> lastSentTo(String email, String phone, Instant now) {
        return Optional.ofNullable(jdbc.queryForObject("SELECT MAX(sent_at) FROM recovery_contact_ticket"
                + " WHERE (new_phone = ? OR new_email = ?) AND expires_at > ?", Timestamp.class, phone, email,
                Timestamp.from(now))).map(Timestamp::toInstant);
    }

    @Override
    public Optional<RecoveryContactTicket> findById(String ticketId) {
        return jdbc.query("SELECT * FROM recovery_contact_ticket WHERE ticket_id = ?",
                JdbcRecoveryContactRepository::map, ticketId).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RecoveryContactTicket> lockById(String ticketId) {
        return jdbc.query("SELECT * FROM recovery_contact_ticket WHERE ticket_id = ? FOR UPDATE",
                JdbcRecoveryContactRepository::map, ticketId).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(RecoveryContactTicket t) {
        jdbc.update("UPDATE recovery_contact_ticket SET attempts_left = ?, confirmed_at = ?, expires_at = ?"
                        + " WHERE ticket_id = ?", t.getAttemptsLeft(),
                t.getConfirmedAt() == null ? null : Timestamp.from(t.getConfirmedAt()),
                Timestamp.from(t.getExpiresAt()), t.getTicketId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(String ticketId) {
        jdbc.update("DELETE FROM recovery_contact_ticket WHERE ticket_id = ?", ticketId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int deleteExpired(Instant now) {
        return jdbc.update("DELETE FROM recovery_contact_ticket WHERE expires_at <= ?", Timestamp.from(now));
    }

    private static RecoveryContactTicket map(ResultSet rs, int row) throws SQLException {
        Timestamp confirmedAt = rs.getTimestamp("confirmed_at");
        return new RecoveryContactTicket(rs.getString("ticket_id"), rs.getString("new_email"),
                rs.getString("new_phone"), rs.getString("email_code_hash"), rs.getString("phone_code_hash"),
                rs.getTimestamp("sent_at").toInstant(), rs.getTimestamp("expires_at").toInstant(),
                rs.getInt("attempts_left"), confirmedAt == null ? null : confirmedAt.toInstant());
    }
}
