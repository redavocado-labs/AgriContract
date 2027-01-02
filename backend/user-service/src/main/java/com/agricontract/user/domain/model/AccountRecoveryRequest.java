package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;
import com.agricontract.user.domain.model.vo.SystemCloseReason;
import lombok.Getter;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A recovery by identity papers, when the email and the phone are both lost or the phone changes (design §14, D141,
 * D171). userId is null when nothing matched the old email or phone; such a request can only be rejected.
 */
@Getter
public class AccountRecoveryRequest {
    private final String requestId;
    private final String userId;
    private final Submission submission;
    private final Instant submittedAt;
    private AccountRecoveryStatus status;
    private Instant waitUntil;
    private String objectionTokenHash;
    private String decidedBy;
    private Instant closedAt;
    private SystemCloseReason systemCloseReason;
    // Null while SUBMITTED, when nothing matched, or when the account had no verified phone.
    private String oldPhone;

    // What the public form carried; the files are file-service ids. businessRegistrationFileId may be null.
    public record Submission(String accountEmailOrPhone, String fullName, String idNumber, String newEmail,
                             String newPhone, String idDocumentFileId, String businessRegistrationFileId) {
        public List<String> fileIds() {
            return businessRegistrationFileId == null ? List.of(idDocumentFileId)
                    : List.of(idDocumentFileId, businessRegistrationFileId);
        }

        public Optional<String> fileId(RecoveryDocumentType type) {
            return Optional.ofNullable(type == RecoveryDocumentType.ID_DOCUMENT ? idDocumentFileId
                    : businessRegistrationFileId);
        }

        // Identity data stays out of logs.
        @Override
        public String toString() {
            return "Submission[...]";
        }
    }

    public AccountRecoveryRequest(String requestId, String userId, Submission submission, Instant submittedAt,
                                  AccountRecoveryStatus status, Instant waitUntil, String objectionTokenHash,
                                  String decidedBy, Instant closedAt, SystemCloseReason systemCloseReason,
                                  String oldPhone) {
        this.requestId = requestId;
        this.userId = userId;
        this.submission = submission;
        this.submittedAt = submittedAt;
        this.status = status;
        this.waitUntil = waitUntil;
        this.objectionTokenHash = objectionTokenHash;
        this.decidedBy = decidedBy;
        this.closedAt = closedAt;
        this.systemCloseReason = systemCloseReason;
        this.oldPhone = oldPhone;
    }

    public static AccountRecoveryRequest submitted(String requestId, String userId, Submission submission,
                                                   Instant now) {
        return new AccountRecoveryRequest(requestId, userId, submission, now, AccountRecoveryStatus.SUBMITTED, null,
                null, null, null, null, null);
    }

    /** The verified phone of the account when the request leaves SUBMITTED; completing it replaces that phone. */
    public void keepOldPhone(String phone) {
        this.oldPhone = phone;
    }

    /** First approval: the wait starts and the notices carry the "Not me" token. */
    public void startWaiting(String operatorId, Instant until, String tokenHash) {
        requireDecidable();
        if (status != AccountRecoveryStatus.SUBMITTED) {
            throw stateConflict("approve");
        }
        requireAccount();
        this.status = AccountRecoveryStatus.WAITING;
        this.waitUntil = until;
        this.objectionTokenHash = tokenHash;
        this.decidedBy = operatorId;
    }

    /** Approval after an objection: no second wait. */
    public void approveAfterObjection(String operatorId, Instant now) {
        if (status != AccountRecoveryStatus.OBJECTED) {
            throw stateConflict("approve");
        }
        this.decidedBy = operatorId;
        close(AccountRecoveryStatus.COMPLETED, now);
    }

    public void reject(String operatorId, Instant now) {
        requireDecidable();
        this.decidedBy = operatorId;
        close(AccountRecoveryStatus.REJECTED, now);
    }

    public boolean hasToken(String tokenHash) {
        return objectionTokenHash != null && objectionTokenHash.equals(tokenHash);
    }

    /**
     * The system rejects an open request; nobody decided this, so decidedBy is null. REJECTED and not OBJECTED: an
     * objected request can still be approved, and it keeps the account from signing.
     */
    public void closeBySystem(SystemCloseReason reason, Instant now) {
        if (!isOpen()) {
            throw stateConflict("close");
        }
        this.decidedBy = null;
        this.systemCloseReason = reason;
        close(AccountRecoveryStatus.REJECTED, now);
    }

    public boolean isOpen() {
        return status == AccountRecoveryStatus.SUBMITTED || status == AccountRecoveryStatus.WAITING
                || status == AccountRecoveryStatus.OBJECTED;
    }

    /** "Not me": an OPERATOR looks again. */
    public void stop() {
        if (status != AccountRecoveryStatus.WAITING) {
            throw stateConflict("stop");
        }
        this.status = AccountRecoveryStatus.OBJECTED;
    }

    public boolean isDue(Instant now) {
        return status == AccountRecoveryStatus.WAITING && now.isAfter(waitUntil);
    }

    public void completeAfterWait(Instant now) {
        if (!isDue(now)) {
            throw stateConflict("complete");
        }
        close(AccountRecoveryStatus.COMPLETED, now);
    }

    private void close(AccountRecoveryStatus end, Instant now) {
        this.status = end;
        this.closedAt = now;
    }

    private void requireDecidable() {
        if (status != AccountRecoveryStatus.SUBMITTED && status != AccountRecoveryStatus.OBJECTED) {
            throw stateConflict("decide");
        }
    }

    private void requireAccount() {
        if (userId == null) {
            throw new AccountRecoveryConflictException(AccountRecoveryConflictException.ACCOUNT_NOT_MATCHED,
                    "no account matches the old email or phone; the request can only be rejected");
        }
    }

    private AccountRecoveryConflictException stateConflict(String action) {
        return new AccountRecoveryConflictException(AccountRecoveryConflictException.STATE_CONFLICT,
                "cannot " + action + " a request that is " + status);
    }
}
