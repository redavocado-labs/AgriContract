package com.agricontract.user.application.usecase;

import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.UnverifiedAccountPolicy;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.EmailVerificationChallengeRepository;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import com.agricontract.user.domain.repository.PhoneVerificationChallengeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Deletes self-registered accounts whose email was not verified in time (D59, design §2.3).
 * <p>
 * Candidates come from Keycloak, so an account that never reached the profile form is found too. Keycloak's flag is
 * only a copy: before deleting, the profile row is locked and read. If it says verified, Keycloak missed the update
 * at confirm time; the flag is set again and nothing is deleted. Otherwise the profile rows go and the Keycloak
 * account is deleted last, inside the same transaction, so a Keycloak failure keeps the rows. A confirm locks the
 * same row first, so it either finishes before (and the account is kept) or waits and then finds no profile.
 * One account failing does not stop the others; the next run tries it again.
 * <p>
 * KYC documents may be uploaded before the email is verified, so they go first (#502): file, then row marked removed,
 * each in its own transaction. If file-service or Keycloak then fails the account is kept, and a document whose file
 * is gone is never still listed, even if the user verifies before the next run.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PurgeUnverifiedAccountsUseCaseImpl implements PurgeUnverifiedAccountsUseCase {
    private final IdentityAccounts accounts;
    private final UserProfileRepository userProfileRepository;
    private final EmailVerificationChallengeRepository challengeRepository;
    private final PhoneVerificationChallengeRepository phoneChallenges;
    private final PhoneRecoveryRepository phoneRecoveries;
    private final KycDocumentRepository documents;
    private final KycFileStore fileStore;
    private final UnverifiedAccountPolicy policy;
    private final Clock clock;
    private final TransactionRunner transactionRunner;

    @Override
    public int execute() {
        Instant cutoff = policy.deletionCutoff(Instant.now(clock));
        List<String> candidates;
        try {
            candidates = accounts.unverifiedSelfRegisteredCreatedBefore(cutoff);
        } catch (IdentityProviderUnavailableException e) {
            log.warn("event=unverified_account_purge_skipped reason=keycloak_unavailable");
            return 0;
        }
        int deleted = 0;
        for (String userId : candidates) {
            try {
                if (purge(userId)) {
                    deleted++;
                }
            } catch (RuntimeException e) {
                log.warn("event=unverified_account_purge_failed userId={} reason={}", userId,
                        e.getClass().getSimpleName());
            }
        }
        return deleted;
    }

    private enum Outcome { DELETED, VERIFIED, NEW_DOCUMENT }

    // True when the account was deleted, false when it is kept.
    private boolean purge(String userId) {
        for (KycDocument document : documents.findActiveByUser(userId)) {
            removeDocument(userId, document.getDocumentId());
        }
        Outcome outcome = transactionRunner.inTransaction(() -> {
            Optional<UserProfile> profile = userProfileRepository.findByIdForUpdate(new UserId(userId));
            if (profile.isPresent() && profile.get().isEmailVerified()) {
                return Outcome.VERIFIED;
            }
            // An upload takes the same profile lock: it was recorded before this point, or finds no profile.
            if (documents.countActive(userId) > 0) {
                return Outcome.NEW_DOCUMENT;
            }
            documents.deleteAllByUser(userId);
            // A phone code is keyed by the login, so it may exist without a profile.
            phoneChallenges.deleteByUserId(userId);
            phoneRecoveries.deleteChallenge(userId);
            phoneRecoveries.deleteTicket(userId);
            if (profile.isPresent()) {
                challengeRepository.deleteByUserId(userId);
                userProfileRepository.deleteById(profile.get().getUserId());
            }
            accounts.delete(userId);
            return Outcome.DELETED;
        });
        if (outcome == Outcome.VERIFIED) {
            accounts.markEmailVerified(userId);
            log.info("event=keycloak_email_verified_resynced userId={}", userId);
            return false;
        }
        if (outcome == Outcome.NEW_DOCUMENT) {
            log.info("event=unverified_account_purge_postponed userId={} reason=document_uploaded_meanwhile", userId);
            return false;
        }
        log.info("event=unverified_account_deleted userId={}", userId);
        return true;
    }

    // deleteFile is idempotent, so a failed commit is finished by the next run. An unverified profile has no
    // organization application (it needs a verified email), so no document here is evidence of one.
    private void removeDocument(String userId, String documentId) {
        transactionRunner.inTransaction(() -> {
            Optional<UserProfile> profile = userProfileRepository.findByIdForUpdate(new UserId(userId));
            if (profile.isPresent() && profile.get().isEmailVerified()) {
                return;
            }
            documents.findActive(userId, documentId).ifPresent(document -> {
                fileStore.delete(documentId);
                document.remove(Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
                documents.update(document);
            });
        });
    }
}
