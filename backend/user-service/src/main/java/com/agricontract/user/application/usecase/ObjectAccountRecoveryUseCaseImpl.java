package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.AccountRecoveryNotices;
import com.agricontract.user.application.service.NoticeTokens;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.vo.AccountRecoveryStage;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * objectAccountRecovery (design §14): the "Not me" link stops a WAITING request for OPERATOR review. The token is the
 * authorization; an unknown request and a wrong token are the same 404. A second click changes nothing; after the
 * request is closed it is 400.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ObjectAccountRecoveryUseCaseImpl implements ObjectAccountRecoveryUseCase {

    private final AccountRecoveryRequestRepository requests;
    private final UserProfileRepository users;
    private final AccountRecoveryNotices notices;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(String requestId, String token) {
        transactions.inTransaction(() -> {
            AccountRecoveryRequest request = requests.lockById(requestId)
                    .filter(found -> found.hasToken(NoticeTokens.hash(token)))
                    .orElseThrow(() -> new AccountRecoveryNotFoundException(requestId));
            if (request.getStatus() == AccountRecoveryStatus.OBJECTED) {
                return;
            }
            if (request.getStatus() != AccountRecoveryStatus.WAITING) {
                throw new IllegalArgumentException("The recovery request is already closed");
            }
            request.stop();
            requests.update(request);
            users.findById(new UserId(request.getUserId())).ifPresent(account -> notices.send(account,
                    account.verifiedContactEmail(), requestId, AccountRecoveryStage.STOPPED, null, null,
                    OrganizationClock.now(clock)));
            log.info("event=account_recovery_objected requestId={}", requestId);
        });
    }
}
