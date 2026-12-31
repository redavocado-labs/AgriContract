package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.application.port.VerificationEmailSender;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.model.EmailVerificationPolicy;
import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.RecoveryEmailTicket;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.PhoneRecoveryRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * confirmPhoneRecovery (design §14): the right SMS code uses the code up and mails another one to the new email. Every
 * refusal of the code looks the same (RecoveryCodeRejectedException), and a wrong code costs an attempt that commits. A
 * new email another account has proven is 409 and leaves the SMS code usable. When the mail is not sent the ticket is
 * dropped and the user starts again.
 */
@Service
@RequiredArgsConstructor
public class ConfirmPhoneRecoveryUseCaseImpl implements ConfirmPhoneRecoveryUseCase {
    private final UserProfileRepository users;
    private final PhoneRecoveryRepository recoveries;
    private final VerificationCodes codes;
    private final VerificationEmailSender emailSender;
    private final EmailVerificationPolicy policy;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public RecoveryTicketResponse execute(String phone, String code, String newEmail) {
        Issued issued = transactions.inTransaction(() -> confirm(phone, code, newEmail.trim()))
                .orElseThrow(RecoveryCodeRejectedException::new);
        RecoveryEmailTicket ticket = issued.ticket();
        try {
            emailSender.send(UUID.randomUUID().toString(), ticket.getUserId(), ticket.getNewEmail(), issued.code(),
                    ticket.getExpiresAt());
        } catch (RuntimeException sendFailure) {
            transactions.inTransaction(() -> recoveries.deleteTicket(ticket.getUserId()));
            throw sendFailure;
        }
        return new RecoveryTicketResponse(ticket.getTicketId(), ticket.getExpiresAt());
    }

    private Optional<Issued> confirm(String phone, String code, String newEmail) {
        // Profile before challenge, the order of startPhoneRecovery.
        Optional<UserProfile> found = users.findTraderIdByVerifiedPhone(phone)
                .flatMap(id -> users.findByIdForUpdate(new UserId(id)))
                .filter(account -> phone.equals(account.getVerifiedPhone()));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        UserId userId = found.get().getUserId();
        Instant now = Instant.now(clock);
        Optional<PhoneVerificationChallenge> pending = recoveries.lockChallenge(userId.value())
                .filter(c -> phone.equals(c.getPhone()) && !c.isExpired(now) && !c.isExhausted());
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        PhoneVerificationChallenge challenge = pending.get();
        if (!codes.matches(code, challenge.getCodeHash())) {
            challenge.recordWrongCode();
            recoveries.saveChallenge(challenge);
            return Optional.empty();
        }
        if (users.isEmailVerifiedByAnotherUser(newEmail, userId)) {
            throw new EmailAlreadyClaimedException();
        }
        recoveries.deleteChallenge(userId.value());
        String emailCode = codes.newCode();
        RecoveryEmailTicket ticket = new RecoveryEmailTicket(UUID.randomUUID().toString(), userId.value(), phone,
                newEmail, codes.hash(emailCode), now.plusSeconds(policy.expirySeconds()), policy.maxAttempts());
        recoveries.saveTicket(ticket);
        return Optional.of(new Issued(ticket, emailCode));
    }

    private record Issued(RecoveryEmailTicket ticket, String code) {
    }
}
