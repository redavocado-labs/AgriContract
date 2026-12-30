package com.agricontract.user.application.service;

import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * The account holder a command stores (design §10.6c, D172). The bank is asked by the server, never taken from the
 * request, and outside the command's transaction so that a slow bank holds no row lock.
 */
@Component
@RequiredArgsConstructor
public class BankAccountHolders {

    private final BankAccountNames names;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;

    /**
     * An account the bank does not have is a bad request (400): the applicant was to look the name up first.
     *
     * @return null when the Idempotency-Key was already used: the command then answers its first run or refuses, and a
     * repeated request does not depend on the bank
     */
    public String forCommand(String actorId, String operation, UUID key, String fingerprint, String bankCode,
                             String accountNumber, Supplier<String> expectedHolderName) {
        boolean alreadyUsed = transactions.inTransaction(
                () -> idempotency.lookup(actorId, operation, key, fingerprint).isPresent());
        if (alreadyUsed) {
            return null;
        }
        return names.holderOf(bankCode, accountNumber, expectedHolderName.get())
                .orElseThrow(() -> new IllegalArgumentException("bankAccount: the bank has no such account"));
    }
}
