package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PhoneVerificationConfirmation;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.PhoneVerificationChallengeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Checks the SMS code (design §14, D141). On the onboarding page there is no profile yet: the challenge is marked
 * verified and register copies the phone onto the new profile. An account registered before D141 (no verified phone)
 * gets the phone on its profile at once. A wrong code is returned as Rejected so the counted attempt commits.
 * A phone another account verified meanwhile gets 409 PHONE_ALREADY_CLAIMED; the unique key on verified_phone
 * settles a race between two profiles.
 */
@Service
@RequiredArgsConstructor
public class ConfirmPhoneVerificationUseCaseImpl implements ConfirmPhoneVerificationUseCase {
    private final UserProfileRepository userProfileRepository;
    private final PhoneVerificationChallengeRepository challengeRepository;
    private final VerificationCodes codes;
    private final Clock clock;
    private final TransactionRunner transactionRunner;

    @Override
    public PhoneVerificationConfirmation execute(String userId, String code) {
        return transactionRunner.inTransaction(() -> confirm(userId, code));
    }

    private PhoneVerificationConfirmation confirm(String userId, String code) {
        UserId id = new UserId(userId);
        Optional<UserProfile> profile = userProfileRepository.findByIdForUpdate(id);
        Optional<PhoneVerificationChallenge> pending = challengeRepository.findByUserIdForUpdate(userId);
        if (profile.isPresent() && profile.get().isPhoneVerified()) {
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.ALREADY_VERIFIED,
                    "the phone is already verified; it changes only through account recovery");
        }
        PhoneVerificationChallenge challenge = pending.orElseThrow(() -> new PhoneVerificationConflictException(
                PhoneVerificationConflictException.NOT_REQUESTED, "request a verification code first"));
        if (challenge.isVerified()) {
            // Confirmed already, profile not submitted yet: nothing more to prove.
            return new PhoneVerificationConfirmation.Verified();
        }

        Instant now = Instant.now(clock);
        if (challenge.isExpired(now)) {
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.EXPIRED,
                    "the code has expired; request a new one");
        }
        if (challenge.isExhausted()) {
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.ATTEMPTS_EXHAUSTED,
                    "too many wrong codes; request a new one");
        }
        if (!codes.matches(code, challenge.getCodeHash())) {
            challenge.recordWrongCode();
            challengeRepository.save(challenge);
            return new PhoneVerificationConfirmation.Rejected(challenge.getAttemptsLeft());
        }
        if (userProfileRepository.isPhoneVerifiedByAnotherUser(challenge.getPhone(), id)) {
            throw new PhoneAlreadyClaimedException();
        }

        if (profile.isPresent()) {
            UserProfile existing = profile.get();
            existing.markPhoneVerified(challenge.getPhone(), now);
            userProfileRepository.update(existing);
            challengeRepository.deleteByUserId(userId);
        } else {
            challenge.markVerified(now);
            challengeRepository.save(challenge);
        }
        return new PhoneVerificationConfirmation.Verified();
    }
}
