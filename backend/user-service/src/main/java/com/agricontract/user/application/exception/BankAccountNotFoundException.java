package com.agricontract.user.application.exception;

// 404 of lookupBankAccountName: the bank has no such account.
public class BankAccountNotFoundException extends RuntimeException {
    public static final String CODE = "ACCOUNT_NOT_FOUND";

    public BankAccountNotFoundException() {
        super("The bank has no such account");
    }
}
