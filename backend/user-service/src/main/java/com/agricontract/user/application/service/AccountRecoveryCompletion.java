package com.agricontract.user.application.service;

import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStage;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.EmailVerificationChallengeRepository;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * The end of a recovery by papers: the new email and phone replace the old ones on the profile and in Keycloak. userId
 * stays, so contracts, signatures and history do not change; the old password and sessions end (D183). The sender is
 * told at the new email (D184). Keycloak is called last, inside the caller's transaction (as
 * LockStaffAccountUseCaseImpl): when it fails nothing changed, and a repeat after a failed commit does the same again.
 */
@Component
@RequiredArgsConstructor
public class AccountRecoveryCompletion {

    private final UserProfileRepository users;
    private final EmailVerificationChallengeRepository emailChallenges;
    private final PhoneRecoveryRepository phoneRecoveries;
    private final AccountRecoveryNotices notices;
    private final IdentityAccounts identityAccounts;

    /** The account's row must be locked by the caller; the request is already COMPLETED and stored. */
    public void apply(AccountRecoveryRequest request, UserProfile account, Instant now) {
        String oldEmail = account.verifiedContactEmail();
        requireContactsFree(request, account.getUserId());
        account.replaceContacts(request.getSubmission().newEmail(), request.getSubmission().newPhone(), now);
        users.update(account);
        // Codes sent to the old contacts prove nothing any more.
        emailChallenges.deleteByUserId(request.getUserId());
        phoneRecoveries.deleteChallenge(request.getUserId());
        phoneRecoveries.deleteTicket(request.getUserId());
        notices.send(account, oldEmail, request.getRequestId(), AccountRecoveryStage.COMPLETED, null, null, now);
        notices.sendResult(request, now);
        identityAccounts.moveLogin(request.getUserId(), request.getSubmission().newEmail());
    }

    public void requireContactsFree(AccountRecoveryRequest request, UserId userId) {
        if (users.isEmailVerifiedByAnotherUser(request.getSubmission().newEmail(), userId)) {
            throw new EmailAlreadyClaimedException();
        }
        if (users.isPhoneVerifiedByAnotherUser(request.getSubmission().newPhone(), userId)) {
            throw new PhoneAlreadyClaimedException();
        }
    }
}
