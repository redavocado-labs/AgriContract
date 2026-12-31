package com.agricontract.user.application.usecase;

import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.AccountRecoveryCompletion;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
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
 * fails (Keycloak down) stays WAITING for the next run. When another account proved the new email or phone during the
 * wait the recovery cannot be applied: it goes back to an OPERATOR, like an objection.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompleteDueAccountRecoveriesUseCaseImpl implements CompleteDueAccountRecoveriesUseCase {

    static final int BATCH = 100;

    private final AccountRecoveryRequestRepository requests;
    private final UserProfileRepository users;
    private final AccountRecoveryCompletion completion;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public int execute() {
        int completed = 0;
        for (String requestId : requests.findDue(Instant.now(clock), BATCH)) {
            try {
                if (transactions.inTransaction(() -> complete(requestId))) {
                    completed++;
                }
            } catch (EmailAlreadyClaimedException | PhoneAlreadyClaimedException | IdentityAccountExistsException e) {
                log.warn("event=account_recovery_contacts_taken requestId={} reason={}", requestId,
                        e.getClass().getSimpleName());
                transactions.inTransaction(() -> backToOperator(requestId));
            } catch (RuntimeException e) {
                log.error("event=account_recovery_completion_failed requestId={}", requestId, e);
            }
        }
        return completed;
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

    private void backToOperator(String requestId) {
        requests.lockById(requestId).filter(r -> r.getStatus() == AccountRecoveryStatus.WAITING).ifPresent(r -> {
            r.stop();
            requests.update(r);
        });
    }
}
