package com.agricontract.user.application.dto;

// BankAccountNameLookupResult. matchesLegalName is null when there is no legal name to compare with.
public record BankAccountNameLookupResult(String bankCode, String maskedAccountNumber, String accountHolderName,
                                          Boolean matchesLegalName) {
}
