package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.SystemCloseReason;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class JdbcAccountRecoveryRequestRepository implements AccountRecoveryRequestRepository {

    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(AccountRecoveryRequest r) {
        AccountRecoveryRequest.Submission s = r.getSubmission();
        jdbc.update("INSERT INTO account_recovery_request (request_id, user_id, status, account_email_or_phone,"
                        + " full_name, id_number, new_email, new_phone, id_document_file_id,"
                        + " business_registration_file_id, submitted_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                r.getRequestId(), r.getUserId(), r.getStatus().name(), s.accountEmailOrPhone(), s.fullName(),
                s.idNumber(), s.newEmail(), s.newPhone(), s.idDocumentFileId(), s.businessRegistrationFileId(),
                Timestamp.from(r.getSubmittedAt()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(AccountRecoveryRequest r) {
        try {
            jdbc.update("UPDATE account_recovery_request SET status = ?, wait_until = ?, objection_token_hash = ?,"
                            + " decided_by = ?, closed_at = ?, system_close_reason = ?, old_phone = ? WHERE request_id = ?",
                    r.getStatus().name(), timestamp(r.getWaitUntil()), r.getObjectionTokenHash(), r.getDecidedBy(),
                    timestamp(r.getClosedAt()),
                    r.getSystemCloseReason() == null ? null : r.getSystemCloseReason().name(), r.getOldPhone(),
                    r.getRequestId());
        } catch (DuplicateKeyException otherPending) {
            throw new AccountRecoveryConflictException(AccountRecoveryConflictException.ALREADY_PENDING,
                    "another recovery request of this account is WAITING or OBJECTED");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDecision(String requestId, String operatorId, boolean approve, String reason, Instant at) {
        jdbc.update("INSERT INTO account_recovery_decision (request_id, operator_id, decision, reason, decided_at)"
                        + " VALUES (?, ?, ?, ?, ?)", requestId, operatorId, approve ? "APPROVE" : "REJECT", reason,
                Timestamp.from(at));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<AccountRecoveryRequest> lockById(String requestId) {
        return jdbc.query("SELECT * FROM account_recovery_request WHERE request_id = ? FOR UPDATE",
                JdbcAccountRecoveryRequestRepository::map, requestId).stream().findFirst();
    }

    @Override
    public Optional<AccountRecoveryRequest> findById(String requestId) {
        return jdbc.query("SELECT * FROM account_recovery_request WHERE request_id = ?",
                JdbcAccountRecoveryRequestRepository::map, requestId).stream().findFirst();
    }

    @Override
    public List<String> findOpenIds(String userId) {
        return jdbc.queryForList("SELECT request_id FROM account_recovery_request WHERE user_id = ?"
                + " AND status IN ('SUBMITTED', 'WAITING', 'OBJECTED') ORDER BY request_id", String.class, userId);
    }

    @Override
    public List<Decision> findDecisions(String requestId) {
        return jdbc.query("SELECT * FROM account_recovery_decision WHERE request_id = ? ORDER BY id",
                (rs, row) -> new Decision(rs.getString("operator_id"), rs.getString("decision").equals("APPROVE"),
                        rs.getString("reason"), rs.getTimestamp("decided_at").toInstant()), requestId);
    }

    @Override
    public UserProfileRepository.PageSlice<AccountRecoveryRequest> page(AccountRecoveryStatus status, int page,
                                                                        int size) {
        String filter = status == null ? null : status.name();
        List<AccountRecoveryRequest> content = jdbc.query("SELECT * FROM account_recovery_request"
                        + " WHERE (? IS NULL OR status = ?) ORDER BY submitted_at, request_id LIMIT ? OFFSET ?",
                JdbcAccountRecoveryRequestRepository::map, filter, filter, size, (long) page * size);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM account_recovery_request"
                + " WHERE (? IS NULL OR status = ?)", Long.class, filter, filter);
        return new UserProfileRepository.PageSlice<>(content, total == null ? 0 : total);
    }

    @Override
    public List<String> findDue(Instant now, int limit) {
        return jdbc.queryForList("SELECT request_id FROM account_recovery_request WHERE status = 'WAITING'"
                + " AND wait_until < ? ORDER BY wait_until LIMIT ?", String.class, Timestamp.from(now), limit);
    }

    @Override
    public boolean isPending(String userId) {
        Integer pending = jdbc.queryForObject("SELECT COUNT(*) FROM account_recovery_request"
                + " WHERE pending_user_id = ?", Integer.class, userId);
        return pending != null && pending > 0;
    }

    private static AccountRecoveryRequest map(ResultSet rs, int row) throws SQLException {
        String closeReason = rs.getString("system_close_reason");
        return new AccountRecoveryRequest(rs.getString("request_id"), rs.getString("user_id"),
                new AccountRecoveryRequest.Submission(rs.getString("account_email_or_phone"),
                        rs.getString("full_name"), rs.getString("id_number"), rs.getString("new_email"),
                        rs.getString("new_phone"), rs.getString("id_document_file_id"),
                        rs.getString("business_registration_file_id")),
                rs.getTimestamp("submitted_at").toInstant(), AccountRecoveryStatus.valueOf(rs.getString("status")),
                instant(rs, "wait_until"), rs.getString("objection_token_hash"), rs.getString("decided_by"),
                instant(rs, "closed_at"), closeReason == null ? null : SystemCloseReason.valueOf(closeReason),
                rs.getString("old_phone"));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
