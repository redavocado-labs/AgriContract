package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.OtpSmsSender;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.application.service.RecoverySmsLimit;
import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.PhoneVerificationPolicy;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository.PendingStart;
import com.agricontract.user.domain.repository.RecoverySmsCountRepository.Scope;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The second half of startPhoneRecovery (design §14, D187): texts a code to the verified phone of a BUYER or SELLER. An
 * unknown phone, a code sent less than the cooldown ago, the daily limit (D183) and a failed SMS are only logged. As for
 * the onboarding code, the challenge commits before the SMS goes out and is expired again when the SMS is not sent.
 * <p>
 * A phone is removed once handled, whatever the result: the user asks again. Two replicas handling the same row, or a
 * row left by a crash, do not text twice: the second one meets the cooldown.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SendPhoneRecoveryCodesUseCaseImpl implements SendPhoneRecoveryCodesUseCase {

    static final int BATCH = 20;

    private final UserProfileRepository users;
    private final PhoneRecoveryRepository recoveries;
    private final VerificationCodes codes;
    private final OtpSmsSender sender;
    private final RecoverySmsLimit smsLimit;
    private final PhoneVerificationPolicy policy;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute() {
        List<PendingStart> starts = transactions.inTransaction(() -> recoveries.nextStarts(BATCH));
        for (PendingStart start : starts) {
            try {
                issue(start.phone());
            } catch (RuntimeException e) {
                log.warn("event=phone_recovery_code_not_sent reason={}", e.getClass().getSimpleName());
            }
            transactions.inTransaction(() -> recoveries.deleteStart(start.id()));
        }
    }

    private void issue(String phone) {
        Optional<Issued> issued = transactions.inTransaction(() -> store(phone));
        if (issued.isEmpty()) {
            return;
        }
        PhoneVerificationChallenge challenge = issued.get().challenge();
        try {
            sender.send(UUID.randomUUID().toString(), challenge.getUserId(), phone, issued.get().code(),
                    challenge.getExpiresAt(), OtpSmsSender.Purpose.RECOVER_ACCOUNT);
        } catch (RuntimeException sendFailure) {
            transactions.inTransaction(() -> recoveries.expireChallengeIfCode(challenge.getUserId(),
                    challenge.getCodeHash(), Instant.now(clock)));
            throw sendFailure;
        }
    }

    private Optional<Issued> store(String phone) {
        Optional<UserProfile> account = users.findTraderIdByVerifiedPhone(phone)
                .flatMap(id -> users.findByIdForUpdate(new UserId(id)))
                .filter(found -> phone.equals(found.getVerifiedPhone()));
        if (account.isEmpty()) {
            return Optional.empty();
        }
        String userId = account.get().getUserId().value();
        Instant now = Instant.now(clock);
        policy.ensureCanResend(recoveries.lockChallenge(userId).orElse(null), now);
        // The code already out stays usable.
        if (!smsLimit.take(Scope.ACCOUNT, userId, now)) {
            log.info("event=phone_recovery_daily_limit userId={}", userId);
            return Optional.empty();
        }
        String code = codes.newCode();
        PhoneVerificationChallenge challenge = PhoneVerificationChallenge.issue(userId, phone, codes.hash(code), now,
                policy);
        recoveries.saveChallenge(challenge);
        return Optional.of(new Issued(challenge, code));
    }

    private record Issued(PhoneVerificationChallenge challenge, String code) {
    }
}
