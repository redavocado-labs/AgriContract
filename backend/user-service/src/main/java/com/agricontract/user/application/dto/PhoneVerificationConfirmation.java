package com.agricontract.user.application.dto;

// Outcome of a confirm that got as far as checking the code. A wrong code is a result, not an exception, so the
// counted attempt commits (D44); the web layer turns Rejected into a 400, as for email.
public sealed interface PhoneVerificationConfirmation {

    record Verified() implements PhoneVerificationConfirmation {
    }

    record Rejected(int attemptsLeft) implements PhoneVerificationConfirmation {
    }
}
