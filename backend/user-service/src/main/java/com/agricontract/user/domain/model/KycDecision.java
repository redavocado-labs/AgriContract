package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.VerificationStatus;

import java.time.Instant;

// One verify or reject of a profile (#911), kept for good; the profile itself remembers only the latest.
// reason: why it was rejected, null for a verify and for decisions made before the history existed.
public record KycDecision(String userId, VerificationStatus decision, String actorId, String reason,
                          Instant decidedAt) {

    public static KycDecision latestOf(UserProfile decided) {
        return new KycDecision(decided.getUserId().value(), decided.getVerificationStatus(),
                decided.getVerifiedByActorId(), decided.getRejectionReason(), decided.getVerifiedAt());
    }
}
