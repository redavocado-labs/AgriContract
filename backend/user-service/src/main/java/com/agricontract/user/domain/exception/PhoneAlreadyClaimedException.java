package com.agricontract.user.domain.exception;

// 409: another account has already verified this phone (one phone per account, D141). The message never names that
// account or repeats the number.
public class PhoneAlreadyClaimedException extends RuntimeException {
    public static final String REASON = "PHONE_ALREADY_CLAIMED";

    public PhoneAlreadyClaimedException() {
        super(REASON + ": this phone is already verified by another account");
    }
}
