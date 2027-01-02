package com.agricontract.user.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.DecideAccountRecoveryCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.AccountRecoveryCompletion;
import com.agricontract.user.application.service.AccountRecoveryNotices;
import com.agricontract.user.application.service.RecoveryContactOwners;
import com.agricontract.user.application.service.RecoveryDocumentScans;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.NoticeTokens;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStage;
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
 * decideAccountRecoveryRequest (design §14, D171). The first APPROVE starts the wait of 2 business days and mails the
 * "Not me" link; an APPROVE after an objection completes the recovery at once; REJECT closes the request. The reason
 * carries the result of the call to the old phone. An approval needs every file scanned clean, as KYC does. A new email
 * or phone of another account is 409 and changes nothing; after an objection that includes an email on a login that
 * never verified it, since nothing would wait for its purge (D187).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DecideAccountRecoveryRequestUseCaseImpl implements DecideAccountRecoveryRequestUseCase {

    static final String OPERATION = "DECIDE_ACCOUNT_RECOVERY";
    static final int WAIT_BUSINESS_DAYS = 2;

    private final AccountRecoveryRequestRepository requests;
    private final UserProfileRepository users;
    private final RecoveryDocumentScans scans;
    private final AccountRecoveryNotices notices;
    private final AccountRecoveryCompletion completion;
    private final RecoveryContactOwners contactOwners;
    private final IdempotencyStore idempotency;
    private final VietnamBusinessDays calendar;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public AccountRecoveryRequestResponse execute(DecideAccountRecoveryCommand c) {
        return transactions.inTransaction(() -> {
            ActingStaff.requireUnlockedForUpdate(users, c.actorId());
            AccountRecoveryRequest request = requests.lockById(c.requestId())
                    .orElseThrow(() -> new AccountRecoveryNotFoundException(c.requestId()));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(c.requestId(), Boolean.toString(c.approve()), c.reason().trim()));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return AccountRecoveryRequestResponse.from(request);
            }
            Instant now = OrganizationClock.now(clock);
            requests.recordDecision(request.getRequestId(), c.actorId(), c.approve(), c.reason().trim(), now);
            if (!c.approve()) {
                if (request.getStatus() == AccountRecoveryStatus.SUBMITTED && request.getUserId() != null) {
                    request.keepOldPhone(users.findById(new UserId(request.getUserId()))
                            .map(UserProfile::getVerifiedPhone).orElse(null));
                }
                request.reject(c.actorId(), now);
                requests.update(request);
                notices.sendResult(request, now);
            } else if (request.getStatus() == AccountRecoveryStatus.OBJECTED) {
                request.approveAfterObjection(c.actorId(), now);
                requests.update(request);
                completion.apply(request, accountForUpdate(request), now);
            } else {
                startWaiting(request, c.actorId(), now);
            }
            log.info("event=account_recovery_decided requestId={} status={} operator={}", request.getRequestId(),
                    request.getStatus(), c.actorId());
            return AccountRecoveryRequestResponse.from(request);
        });
    }

    private void startWaiting(AccountRecoveryRequest request, String operatorId, Instant now) {
        String token = NoticeTokens.newToken();
        request.startWaiting(operatorId, calendar.deadline(now, WAIT_BUSINESS_DAYS), NoticeTokens.hash(token));
        request.getSubmission().fileIds().forEach(scans::requireReady);
        UserProfile account = accountForUpdate(request);
        contactOwners.requireFree(request.getSubmission().newEmail(), request.getSubmission().newPhone(),
                request.getUserId());
        request.keepOldPhone(account.getVerifiedPhone());
        requests.update(request);
        notices.send(account, account.verifiedContactEmail(), request.getRequestId(), AccountRecoveryStage.REQUESTED,
                request.getWaitUntil(), token, now);
    }

    private UserProfile accountForUpdate(AccountRecoveryRequest request) {
        return users.findByIdForUpdate(new UserId(request.getUserId()))
                .orElseThrow(() -> new AccountRecoveryConflictException(
                        AccountRecoveryConflictException.ACCOUNT_NOT_MATCHED, "the account no longer exists"));
    }
}
