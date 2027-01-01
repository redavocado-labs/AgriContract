package com.agricontract.user.application.usecase;

import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.AccountRecoveryCompletion;
import com.agricontract.user.application.service.AccountRecoveryNotices;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.RecoveryContactOwners;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.SystemCloseReason;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/**
 * Completes the requests whose wait ended without an objection (design §14). Each has its own transaction, and one that
 * fails (Keycloak down) stays WAITING for the next run. When another account has the new email or phone by then, the
 * recovery cannot be applied: the request is REJECTED with CONTACT_TAKEN and nothing else changes (D183). An email that
 * is only on a self-registered login that never verified it is worth waiting for: the request stays WAITING until the
 * 24-hour purge has deleted that login (D187).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompleteDueAccountRecoveriesUseCaseImpl implements CompleteDueAccountRecoveriesUseCase {

    static final int BATCH = 100;

    private final AccountRecoveryRequestRepository requests;
    private final UserProfileRepository users;
    private final AccountRecoveryCompletion completion;
    private final AccountRecoveryNotices notices;
    private final RecoveryContactOwners contactOwners;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public int execute() {
        int completed = 0;
        for (String requestId : requests.findDue(Instant.now(clock), BATCH)) {
            try {
                if (settle(requestId)) {
                    completed++;
                }
            } catch (RuntimeException e) {
                log.error("event=account_recovery_completion_failed requestId={}", requestId, e);
            }
        }
        return completed;
    }

    private boolean settle(String requestId) {
        try {
            return transactions.inTransaction(() -> complete(requestId));
        } catch (EmailAlreadyClaimedException | PhoneAlreadyClaimedException e) {
            log.warn("event=account_recovery_contacts_taken requestId={} reason={}", requestId,
                    e.getClass().getSimpleName());
            transactions.inTransaction(() -> closeContactTaken(requestId));
        } catch (IdentityAccountExistsException e) {
            AccountRecoveryRequest request = requests.findById(requestId).orElseThrow();
            if (contactOwners.isOnAPermanentLogin(request.getSubmission().newEmail(), request.getUserId())) {
                log.warn("event=account_recovery_contacts_taken requestId={} reason=permanent_login", requestId);
                transactions.inTransaction(() -> closeContactTaken(requestId));
            } else {
                log.info("event=account_recovery_waits_for_purge requestId={}", requestId);
            }
        }
        return false;
    }

    private boolean complete(String requestId) {
        Instant now = OrganizationClock.now(clock);
        // An objection that committed first is seen here.
        AccountRecoveryRequest request = requests.lockById(requestId).filter(r -> r.isDue(now)).orElse(null);
        if (request == null) {
            return false;
        }
        UserProfile account = users.findByIdForUpdate(new UserId(request.getUserId())).orElseThrow();
        request.completeAfterWait(now);
        requests.update(request);
        completion.apply(request, account, now);
        log.info("event=account_recovery_completed requestId={} userId={}", requestId, request.getUserId());
        return true;
    }

    private void closeContactTaken(String requestId) {
        Instant now = OrganizationClock.now(clock);
        // An objection that committed meanwhile wins: the request is then an OPERATOR's again.
        requests.lockById(requestId).filter(r -> r.isDue(now)).ifPresent(r -> {
            r.closeBySystem(SystemCloseReason.CONTACT_TAKEN, now);
            requests.update(r);
            notices.sendResult(r, now);
        });
    }
}
