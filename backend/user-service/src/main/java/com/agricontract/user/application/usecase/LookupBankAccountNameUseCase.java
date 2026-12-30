package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.BankAccountNameLookupResult;

public interface LookupBankAccountNameUseCase {
    BankAccountNameLookupResult execute(String userId, String taxCode, String bankCode, String accountNumber);
}
