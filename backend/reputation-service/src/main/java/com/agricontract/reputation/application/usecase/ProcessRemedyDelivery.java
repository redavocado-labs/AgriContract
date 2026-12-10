package com.agricontract.reputation.application.usecase;

import com.agricontract.reputation.application.dto.ProcessLockoutCommand;
import com.agricontract.reputation.application.port.RemedyDeliveryReceipts;
import com.agricontract.reputation.application.port.TransactionRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProcessRemedyDelivery {
    private final TransactionRunner transactions;
    private final RemedyDeliveryReceipts receipts;
    private final ProcessLockoutUseCase process;

    public void execute(ProcessLockoutCommand command, String fingerprint, String decisionFingerprint) {
        transactions.inTransaction(() -> {
            if (receipts.claim(command.sourceEventId(), fingerprint)) process.execute(command, decisionFingerprint);
        });
    }
}
