package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * startPhoneRecovery (design §14, D187): only keeps the phone. The account is looked up later, by
 * SendPhoneRecoveryCodesUseCase, so neither the answer nor its timing tells whether the phone has an account.
 */
@Service
@RequiredArgsConstructor
public class StartPhoneRecoveryUseCaseImpl implements StartPhoneRecoveryUseCase {
    private final PhoneRecoveryRepository recoveries;
    private final TransactionRunner transactions;

    @Override
    public void execute(String phone) {
        transactions.inTransaction(() -> recoveries.addStart(phone));
    }
}
