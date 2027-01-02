package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.application.service.AccountRecoveryNotices;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.RecoveryEmailTicket;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStage;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.SystemCloseReason;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.EmailVerificationChallengeRepository;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * confirmRecoveryEmail (design §14): the code sent to the new email moves the account to it, on the profile and in
 * Keycloak, ends the old password and sessions, and tells the old email and the other organization members. Open papers
 * requests of the account are closed (D181): the owner has just proved it is theirs, and a forged request that is still
 * waiting would otherwise replace the new contacts. Keycloak is called last inside the transaction (as
 * LockStaffAccountUseCaseImpl): when it fails nothing changed and the same ticket can be confirmed again.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConfirmRecoveryEmailUseCaseImpl implements ConfirmRecoveryEmailUseCase {
    private final UserProfileRepository users;
    private final PhoneRecoveryRepository recoveries;
    private final AccountRecoveryRequestRepository requests;
    private final EmailVerificationChallengeRepository emailChallenges;
    private final VerificationCodes codes;
    private final AccountRecoveryNotices notices;
    private final IdentityAccounts identityAccounts;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(String ticketId, String code) {
        boolean changed = transactions.inTransaction(() -> confirm(ticketId, code));
        if (!changed) {
            throw new RecoveryCodeRejectedException();
        }
    }

    // False for every refusal of the code, so a counted attempt commits.
    private boolean confirm(String ticketId, String code) {
        Optional<String> owner = recoveries.userIdOfTicket(ticketId);
        // Requests before profile, the order of the OPERATOR's decision and the due job; profile before ticket, the
        // order of confirmPhoneRecovery.
        List<AccountRecoveryRequest> papers = owner.map(requests::findOpenIds).orElse(List.of()).stream()
                .flatMap(id -> requests.lockById(id).stream())
                .filter(AccountRecoveryRequest::isOpen)
                .toList();
        Optional<UserProfile> account = owner.flatMap(id -> users.findByIdForUpdate(new UserId(id)));
        Optional<RecoveryEmailTicket> pending = recoveries.lockTicket(ticketId);
        Instant now = OrganizationClock.now(clock);
        if (account.isEmpty() || pending.isEmpty() || !pending.get().isUsable(now)
                || !pending.get().getPhone().equals(account.get().getVerifiedPhone())) {
            return false;
        }
        UserProfile profile = account.get();
        RecoveryEmailTicket ticket = pending.get();
        if (!codes.matches(code, ticket.getCodeHash())) {
            ticket.recordWrongCode();
            recoveries.updateAttempts(ticket);
            return false;
        }
        if (users.isEmailVerifiedByAnotherUser(ticket.getNewEmail(), profile.getUserId())) {
            throw new EmailAlreadyClaimedException();
        }
        String userId = profile.getUserId().value();
        String oldEmail = profile.verifiedContactEmail();
        profile.replaceEmail(ticket.getNewEmail(), now);
        users.update(profile);
        emailChallenges.deleteByUserId(userId);
        recoveries.deleteTicket(userId);
        papers.forEach(request -> {
            if (request.getStatus() == AccountRecoveryStatus.SUBMITTED) {
                request.keepOldPhone(profile.getVerifiedPhone());
            }
            request.closeBySystem(SystemCloseReason.RECOVERED_BY_PHONE, now);
            requests.update(request);
        });
        notices.send(profile, oldEmail, null, AccountRecoveryStage.RECOVERED_BY_PHONE, null, null, now);
        identityAccounts.moveLogin(userId, ticket.getNewEmail());
        log.info("event=account_recovered_by_phone userId={} closedRequests={}", userId, papers.size());
        return true;
    }
}
