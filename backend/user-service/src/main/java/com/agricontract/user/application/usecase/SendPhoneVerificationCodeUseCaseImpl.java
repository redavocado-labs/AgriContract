package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PhoneVerificationSentResponse;
import com.agricontract.user.application.port.OtpSmsSender;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.PhoneVerificationPolicy;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.PhoneVerificationChallengeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Texts a 6-digit code to the phone typed on the onboarding page (design §14, D141). Usually there is no profile yet,
 * so the challenge is keyed by the caller's subject. A phone another account has verified gets 409
 * PHONE_ALREADY_CLAIMED, and an account that already has a verified phone gets 409 PHONE_ALREADY_VERIFIED (no
 * self-service phone change). As for email, the challenge commits before the SMS goes out and is expired again when
 * the SMS is not sent.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SendPhoneVerificationCodeUseCaseImpl implements SendPhoneVerificationCodeUseCase {
    private final UserProfileRepository userProfileRepository;
    private final PhoneVerificationChallengeRepository challengeRepository;
    private final VerificationCodes codes;
    private final OtpSmsSender sender;
    private final PhoneVerificationPolicy policy;
    private final Clock clock;
    private final TransactionRunner transactionRunner;

    @Override
    public PhoneVerificationSentResponse execute(String userId, String phone) {
        Issued issued = transactionRunner.inTransaction(() -> store(userId, phone));
        PhoneVerificationChallenge challenge = issued.challenge();
        try {
            sender.send(UUID.randomUUID().toString(), userId, phone, issued.code(), challenge.getExpiresAt(),
                    OtpSmsSender.Purpose.VERIFY_PHONE);
        } catch (RuntimeException sendFailure) {
            expire(challenge, sendFailure);
            throw sendFailure;
        }
        return new PhoneVerificationSentResponse(challenge.getExpiresAt());
    }

    private Issued store(String userId, String phone) {
        // Profile before challenge, the order confirm uses. Before register there is no profile to lock.
        Optional<UserProfile> profile = userProfileRepository.findByIdForUpdate(new UserId(userId));
        if (profile.isPresent() && profile.get().isPhoneVerified()) {
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.ALREADY_VERIFIED,
                    "the phone is already verified; it changes only through account recovery");
        }
        // No code to a number someone else has verified: it could never be used, and it would text a stranger.
        if (userProfileRepository.isPhoneVerifiedByAnotherUser(phone, new UserId(userId))) {
            throw new PhoneAlreadyClaimedException();
        }

        Instant now = Instant.now(clock);
        policy.ensureCanResend(challengeRepository.findByUserIdForUpdate(userId).orElse(null), now);

        String code = codes.newCode();
        PhoneVerificationChallenge challenge = PhoneVerificationChallenge.issue(userId, phone, codes.hash(code), now,
                policy);
        challengeRepository.save(challenge);
        return new Issued(challenge, code);
    }

    private void expire(PhoneVerificationChallenge challenge, RuntimeException sendFailure) {
        try {
            transactionRunner.inTransaction(() -> challengeRepository.expireIfCode(challenge.getUserId(),
                    challenge.getCodeHash(), Instant.now(clock)));
        } catch (RuntimeException expireFailure) {
            log.warn("Could not expire the unsent phone code of user {}: {}", challenge.getUserId(),
                    expireFailure.getClass().getSimpleName());
            sendFailure.addSuppressed(expireFailure);
        }
    }

    private record Issued(PhoneVerificationChallenge challenge, String code) {
    }
}
