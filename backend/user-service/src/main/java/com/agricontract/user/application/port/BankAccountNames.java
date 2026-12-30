package com.agricontract.user.application.port;

import java.util.Optional;

public interface BankAccountNames {

    /**
     * The holder name of an account, as the bank has it (bank-service lookupBankAccountHolder, D142).
     *
     * @param expectedHolderName the organization's legal name, may be null; the simulated bank answers with it for an
     *                           account it does not know yet, in demo stacks only
     * @return empty when the bank has no such account
     * @throws com.agricontract.user.application.exception.DependencyUnavailableException when the bank does not answer
     */
    Optional<String> holderOf(String bankCode, String accountNumber, String expectedHolderName);
}
