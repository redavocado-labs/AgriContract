package com.agricontract.user.domain.exception;

// 400: register without a phone verified by SMS code, or with another number than the verified one (D141).
public class PhoneNotVerifiedException extends RuntimeException {
    public static final String REASON = "PHONE_NOT_VERIFIED";

    public PhoneNotVerifiedException() {
        super(REASON + ": verify the phone with the SMS code before submitting the profile");
    }
}
