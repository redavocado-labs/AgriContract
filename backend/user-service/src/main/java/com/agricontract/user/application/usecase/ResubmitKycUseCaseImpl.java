package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.KycResubmissionRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.NoSuchElementException;

/**
 * resubmitMyKyc (#748): a REJECTED profile with a READY BUSINESS_LICENSE goes back to PENDING, into the KYC queue.
 * A repeat of the same Idempotency-Key is answered 204 again; any other call on a profile that is not REJECTED is
 * 409 VERIFICATION_STATE_CONFLICT, and one without the license 409 KYC_DOCUMENTS_MISSING.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResubmitKycUseCaseImpl implements ResubmitKycUseCase {

    private final UserProfileRepository userProfileRepository;
    private final KycDocumentRepository documents;
    private final KycResubmissionRepository resubmissions;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public void execute(String userId, String idempotencyKey) {
        String key = KycDocumentFiles.requireKey(idempotencyKey);
        transactionRunner.inTransaction(() -> {
            UserProfile profile = userProfileRepository.findByIdForUpdate(new UserId(userId))
                    .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
            if (resubmissions.exists(userId, key)) {
                return;
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            profile.resubmit(documents.existsReadyActive(userId, KycDocumentType.BUSINESS_LICENSE), now);
            userProfileRepository.update(profile);
            resubmissions.insert(userId, key, now);
            log.info("event=kyc_resubmitted userId={}", userId);
        });
    }
}
