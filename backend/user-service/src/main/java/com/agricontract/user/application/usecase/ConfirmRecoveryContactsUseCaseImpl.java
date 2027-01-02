package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.port.VerificationCodes;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.model.RecoveryContactTicket;
import com.agricontract.user.domain.repository.RecoveryContactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * confirmRecoveryContacts (design §14, D182): both codes at once. A wrong pair costs one attempt and every refusal
 * looks the same, so the answer never says which code was wrong. The confirmed ticket carries one request within an hour.
 */
@Service
@RequiredArgsConstructor
public class ConfirmRecoveryContactsUseCaseImpl implements ConfirmRecoveryContactsUseCase {
    private final RecoveryContactRepository contacts;
    private final VerificationCodes codes;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public RecoveryTicketResponse execute(String ticketId, String emailCode, String phoneCode) {
        return transactions.inTransaction(() -> confirm(ticketId, emailCode, phoneCode))
                .orElseThrow(RecoveryCodeRejectedException::new);
    }

    // Empty for every refusal, so a counted attempt commits.
    private Optional<RecoveryTicketResponse> confirm(String ticketId, String emailCode, String phoneCode) {
        Instant now = OrganizationClock.now(clock);
        Optional<RecoveryContactTicket> pending = contacts.lockById(ticketId).filter(t -> t.isConfirmable(now));
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        RecoveryContactTicket ticket = pending.get();
        // Both are always compared, so the timing does not tell them apart either.
        boolean right = codes.matches(emailCode, ticket.getEmailCodeHash())
                & codes.matches(phoneCode, ticket.getPhoneCodeHash());
        if (right) {
            ticket.confirm(now);
        } else {
            ticket.recordWrongCodes();
        }
        contacts.update(ticket);
        return right ? Optional.of(new RecoveryTicketResponse(ticketId, ticket.getExpiresAt())) : Optional.empty();
    }
}
