package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

public record MyEligibilityResponse(boolean canList, boolean canOffer, boolean canSign, List<Blocker> blockers) {

    // until: when the block ends by itself, null when the caller or an OPERATOR has to act.
    public record Blocker(Code code, Instant until) {
    }

    public enum Code {
        EMAIL_NOT_VERIFIED, KYC_DOCUMENTS_MISSING, KYC_PENDING, KYC_REJECTED, AUTHORIZATION_EXPIRED,
        REPUTATION_LOCKED
    }
}
