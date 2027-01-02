package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.port.OtpSmsSender;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.application.port.VerificationEmailSender;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.RecoverySmsLimit;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.model.PhoneVerificationPolicy;
import com.agricontract.user.domain.model.RecoveryContactTicket;
import com.agricontract.user.domain.repository.RecoveryContactRepository;
import com.agricontract.user.domain.repository.RecoverySmsCountRepository.Scope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * startRecoveryContacts (design §14, D182): one code to the new email and another to the new phone of a papers request.
 * No account is looked up, so an email or phone another account uses is not told here but when the form is sent (D187).
 * As for the other codes, the ticket commits before they go out and is dropped when one of them is not sent. There is no
 * account yet, so the ticket id stands in for the recipient's user id.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StartRecoveryContactsUseCaseImpl implements StartRecoveryContactsUseCase {
    private final RecoveryContactRepository contacts;
    private final RecoverySmsLimit smsLimit;
    private final VerificationCodes codes;
    private final VerificationEmailSender emailSender;
    private final OtpSmsSender smsSender;
    private final PhoneVerificationPolicy policy;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public RecoveryTicketResponse execute(String newEmail, String newPhone) {
        String emailCode = codes.newCode();
        String phoneCode = codes.newCode();
        RecoveryContactTicket ticket = transactions.inTransaction(() -> store(newEmail.trim(), newPhone, emailCode,
                phoneCode));
        String ticketId = ticket.getTicketId();
        // The email first: it costs nothing when the SMS is then not sent.
        try {
            emailSender.send(UUID.randomUUID().toString(), ticketId, ticket.getNewEmail(), emailCode,
                    ticket.getExpiresAt());
        } catch (RuntimeException sendFailure) {
            drop(ticket, false, sendFailure);
            throw sendFailure;
        }
        try {
            smsSender.send(UUID.randomUUID().toString(), ticketId, newPhone, phoneCode, ticket.getExpiresAt(),
                    OtpSmsSender.Purpose.VERIFY_PHONE);
        } catch (RuntimeException sendFailure) {
            drop(ticket, true, sendFailure);
            throw sendFailure;
        }
        return new RecoveryTicketResponse(ticketId, ticket.getExpiresAt());
    }

    private RecoveryContactTicket store(String email, String phone, String emailCode, String phoneCode) {
        Instant now = OrganizationClock.now(clock);
        // Counted first: the locked row makes requests for one number take turns. A refusal below rolls it back.
        if (!smsLimit.take(Scope.PHONE, phone, now)) {
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.DAILY_LIMIT,
                    RecoverySmsLimit.CODES_PER_DAY + " codes were already sent to this phone number today");
        }
        contacts.lastSentTo(email, phone, now)
                .filter(sentAt -> now.isBefore(sentAt.plusSeconds(policy.resendCooldownSeconds())))
                .ifPresent(sentAt -> {
                    throw new PhoneVerificationConflictException(PhoneVerificationConflictException.RESEND_TOO_SOON,
                            "A code was sent less than " + policy.resendCooldownSeconds() + "s ago");
                });
        RecoveryContactTicket ticket = new RecoveryContactTicket(UUID.randomUUID().toString(), email, phone,
                codes.hash(emailCode), codes.hash(phoneCode), now, now.plusSeconds(policy.expirySeconds()),
                policy.maxAttempts(), null);
        contacts.insert(ticket);
        return ticket;
    }

    // smsAttempted: a failed SMS may have been delivered, so its code still counts toward the day's limit.
    private void drop(RecoveryContactTicket ticket, boolean smsAttempted, RuntimeException sendFailure) {
        try {
            transactions.inTransaction(() -> {
                contacts.delete(ticket.getTicketId());
                if (!smsAttempted) {
                    smsLimit.giveBack(Scope.PHONE, ticket.getNewPhone(), ticket.getSentAt());
                }
            });
        } catch (RuntimeException dropFailure) {
            log.warn("event=recovery_contact_ticket_not_dropped ticketId={} reason={}", ticket.getTicketId(),
                    dropFailure.getClass().getSimpleName());
            sendFailure.addSuppressed(dropFailure);
        }
    }
}
