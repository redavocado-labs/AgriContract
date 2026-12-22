package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.SetInspectorLicenceCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.StaffAccountAction;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * OPERATOR enters the INSPECTOR licence expiry after checking the licence (user-service design §13, D141). Until the
 * first entry the inspector is not assignable (listEligibleInspectors). A shortening publishes user.staff_account_changed
 * (LICENCE_SHORTENED, no mail); inspection-service compares the new expiry with its own report deadlines. The profile,
 * the idempotency record and the outbox row commit together.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SetInspectorLicenceUseCaseImpl implements SetInspectorLicenceUseCase {
    static final String OPERATION = "SET_INSPECTOR_LICENCE";

    private final UserProfileRepository users;
    private final IdempotencyStore idempotency;
    private final StaffAccountPublisher publisher;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public StaffAccountResponse execute(SetInspectorLicenceCommand command) {
        String reason = command.reason() == null || command.reason().isBlank() ? null : command.reason().trim();
        return transactions.inTransaction(() -> {
            ActingStaff.requireUnlocked(users, command.actorId());
            IdempotencyStore.Outcome outcome = idempotency.claim(command.actorId(), OPERATION,
                    command.idempotencyKey(), RequestFingerprint.of(command.targetUserId(),
                            String.valueOf(command.authorizationExpiresAt()), String.valueOf(reason)));
            if (outcome == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            // BUYER and SELLER accounts are not staff accounts: 404 like an unknown user; other staff roles: 409.
            UserProfile account = users.findByIdForUpdate(new UserId(command.targetUserId()))
                    .filter(p -> p.getRole().isStaff())
                    .orElseThrow(() -> new NoSuchElementException("Staff account not found: " + command.targetUserId()));
            if (outcome == IdempotencyStore.Outcome.REPLAY) {
                return StaffAccountResponse.from(account);
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            boolean shortened = account.setInspectorLicence(command.authorizationExpiresAt(), reason, now);
            UserProfile saved = users.update(account);
            if (shortened) {
                publisher.staffAccountChanged(saved, StaffAccountAction.LICENCE_SHORTENED, command.actorId(), reason,
                        now, List.of());
            }
            log.info("event=inspector_licence_set userId={} expiresAt={} shortened={} actor={}",
                    command.targetUserId(), command.authorizationExpiresAt(), shortened, command.actorId());
            return StaffAccountResponse.from(saved);
        });
    }
}
