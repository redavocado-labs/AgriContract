package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.repository.RecoveryContactRepository;
import com.agricontract.user.domain.repository.RecoverySmsCountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Removes what the public recovery steps leave behind: expired contact tickets, which hold an email and a phone of
 * somebody who may have no account, and the SMS counts of earlier days.
 */
@Service
@RequiredArgsConstructor
public class PurgeRecoveryLeftoversUseCaseImpl implements PurgeRecoveryLeftoversUseCase {
    private final RecoveryContactRepository contacts;
    private final RecoverySmsCountRepository smsCounts;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute() {
        transactions.inTransaction(() -> {
            contacts.deleteExpired(OrganizationClock.now(clock));
        });
        transactions.inTransaction(() -> {
            smsCounts.deleteBefore(OrganizationClock.today(clock));
        });
    }
}
