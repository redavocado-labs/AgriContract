package com.agricontract.user.domain.exception;

// 400 on submitAccountRecoveryRequest: the ticket is unknown, not confirmed, expired or already used (D182).
public class RecoveryContactsNotVerifiedException extends RuntimeException {
    public static final String REASON = "RECOVERY_CONTACTS_NOT_VERIFIED";

    public RecoveryContactsNotVerifiedException() {
        super(REASON + ": confirm the new email and phone first");
    }
}
