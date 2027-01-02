package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.RecoveryEmailTicket;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class JdbcPhoneRecoveryRepository implements PhoneRecoveryRepository {

    private final JdbcTemplate jdbc;

    @Override
    public void addStart(String phone) {
        jdbc.update("INSERT INTO phone_recovery_start (phone) VALUES (?)", phone);
    }

    @Override
    public List<PendingStart> nextStarts(int limit) {
        return jdbc.query("SELECT id, phone FROM phone_recovery_start ORDER BY id LIMIT ?",
                (rs, row) -> new PendingStart(rs.getLong("id"), rs.getString("phone")), limit);
    }

    @Override
    public void deleteStart(long id) {
        jdbc.update("DELETE FROM phone_recovery_start WHERE id = ?", id);
    }

    @Override
    public Optional<PhoneVerificationChallenge> lockChallenge(String userId) {
        return jdbc.query("SELECT * FROM phone_recovery_challenge WHERE user_id = ? FOR UPDATE",
                (rs, row) -> new PhoneVerificationChallenge(rs.getString("user_id"), rs.getString("phone"),
                        rs.getString("code_hash"), rs.getTimestamp("sent_at").toInstant(),
                        rs.getTimestamp("expires_at").toInstant(), rs.getInt("attempts_left"), null),
                userId).stream().findFirst();
    }

    @Override
    public void saveChallenge(PhoneVerificationChallenge c) {
        jdbc.update("REPLACE INTO phone_recovery_challenge (user_id, phone, code_hash, sent_at, expires_at,"
                        + " attempts_left) VALUES (?, ?, ?, ?, ?, ?)", c.getUserId(), c.getPhone(), c.getCodeHash(),
                Timestamp.from(c.getSentAt()), Timestamp.from(c.getExpiresAt()), c.getAttemptsLeft());
    }

    @Override
    public void deleteChallenge(String userId) {
        jdbc.update("DELETE FROM phone_recovery_challenge WHERE user_id = ?", userId);
    }

    @Override
    public void expireChallengeIfCode(String userId, String codeHash, Instant now) {
        jdbc.update("UPDATE phone_recovery_challenge SET expires_at = ? WHERE user_id = ? AND code_hash = ?",
                Timestamp.from(now), userId, codeHash);
    }

    @Override
    public void saveTicket(RecoveryEmailTicket t) {
        jdbc.update("REPLACE INTO recovery_email_ticket (user_id, ticket_id, phone, new_email, code_hash, expires_at,"
                        + " attempts_left) VALUES (?, ?, ?, ?, ?, ?, ?)", t.getUserId(), t.getTicketId(), t.getPhone(),
                t.getNewEmail(), t.getCodeHash(), Timestamp.from(t.getExpiresAt()), t.getAttemptsLeft());
    }

    @Override
    public Optional<String> userIdOfTicket(String ticketId) {
        return jdbc.queryForList("SELECT user_id FROM recovery_email_ticket WHERE ticket_id = ?", String.class,
                ticketId).stream().findFirst();
    }

    @Override
    public Optional<RecoveryEmailTicket> lockTicket(String ticketId) {
        return jdbc.query("SELECT * FROM recovery_email_ticket WHERE ticket_id = ? FOR UPDATE",
                (rs, row) -> new RecoveryEmailTicket(rs.getString("ticket_id"), rs.getString("user_id"),
                        rs.getString("phone"), rs.getString("new_email"), rs.getString("code_hash"),
                        rs.getTimestamp("expires_at").toInstant(), rs.getInt("attempts_left")),
                ticketId).stream().findFirst();
    }

    @Override
    public void updateAttempts(RecoveryEmailTicket ticket) {
        jdbc.update("UPDATE recovery_email_ticket SET attempts_left = ? WHERE ticket_id = ?",
                ticket.getAttemptsLeft(), ticket.getTicketId());
    }

    @Override
    public void deleteTicket(String userId) {
        jdbc.update("DELETE FROM recovery_email_ticket WHERE user_id = ?", userId);
    }
}
