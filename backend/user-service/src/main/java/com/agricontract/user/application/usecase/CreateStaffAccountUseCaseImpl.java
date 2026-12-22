package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.StaffRoleNotAvailableException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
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
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * ADMIN creates an OPERATOR, ARBITRATOR or INSPECTOR account (user-service design §13, D141); ADMIN accounts come only
 * from the seed or the Keycloak console. A new INSPECTOR is not assignable until OPERATOR enters the licence. Keycloak is not
 * in the database transaction, so the login is created first, then the set-password mail is sent, then the profile,
 * the idempotency record and the outbox rows commit together; when any step after the login fails the login is
 * deleted again, so a failed request leaves no account behind. A replay with the same key and request returns the
 * account the first run created.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreateStaffAccountUseCaseImpl implements CreateStaffAccountUseCase {
    static final String OPERATION = "CREATE_STAFF_ACCOUNT";

    private final UserProfileRepository users;
    private final IdentityAccounts identityAccounts;
    private final IdempotencyStore idempotency;
    private final StaffAccountPublisher publisher;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public StaffAccountResponse execute(CreateStaffAccountCommand command) {
        if (command.role() == null || !command.role().isStaff()) {
            throw new IllegalArgumentException("role must be a staff role, not " + command.role());
        }
        if (command.role() == Role.ADMIN) {
            throw new StaffRoleNotAvailableException(
                    "ADMIN accounts come only from the seed or the Keycloak console");
        }
        // Checked before Keycloak is called, so a locked ADMIN creates no login; store() checks again in its transaction.
        ActingStaff.requireUnlocked(users, command.actorId());
        String email = command.email().trim();
        String hash = RequestFingerprint.of(email.toLowerCase(Locale.ROOT), command.displayName().trim(),
                command.role().name());

        Optional<StaffAccountResponse> replay = transactions.inTransaction(() -> replayOf(command, hash));
        if (replay.isPresent()) {
            return replay.get();
        }
        if (users.existsByEmail(email)) {
            throw new EmailAlreadyClaimedException();
        }

        // Two requests with the same key and email racing past the replay check: Keycloak refuses the second email,
        // so the loser gets 409 rather than a replay. Acceptable for an ADMIN form.
        String userId = identityAccounts.createStaffAccount(email, command.displayName().trim(),
                command.role().name());
        try {
            identityAccounts.sendSetPasswordEmail(userId);
            return transactions.inTransaction(() -> store(command, hash, userId, email));
        } catch (RuntimeException e) {
            deleteLogin(userId);
            throw e;
        }
    }

    private Optional<StaffAccountResponse> replayOf(CreateStaffAccountCommand command, String hash) {
        Optional<IdempotencyStore.Outcome> used = idempotency.lookup(command.actorId(), OPERATION,
                command.idempotencyKey(), hash);
        if (used.isEmpty()) {
            return Optional.empty();
        }
        if (used.get() == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        String userId = idempotency.resultOf(command.actorId(), OPERATION, command.idempotencyKey())
                .orElseThrow(() -> new IllegalStateException("Staff account replay without a stored account"));
        return Optional.of(StaffAccountResponse.from(users.findById(new UserId(userId))
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId))));
    }

    private StaffAccountResponse store(CreateStaffAccountCommand command, String hash, String userId, String email) {
        ActingStaff.requireUnlocked(users, command.actorId());
        if (idempotency.claim(command.actorId(), OPERATION, command.idempotencyKey(), hash)
                != IdempotencyStore.Outcome.FIRST) {
            // Another request with this key committed meanwhile; this run's login is deleted by the caller.
            throw new IdempotencyKeyReusedException();
        }
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        UserProfile stored = users.save(UserProfile.createStaff(new UserId(userId), command.displayName(),
                command.role(), email, command.actorId(), now));
        idempotency.recordResult(command.actorId(), OPERATION, command.idempotencyKey(), userId);
        publisher.staffAccountChanged(stored, StaffAccountAction.CREATED, command.actorId(), null, now,
                otherAdmins(command.actorId()));
        log.info("event=staff_account_created userId={} role={} actor={}", userId, command.role(),
                command.actorId());
        return StaffAccountResponse.from(stored);
    }

    private List<UserProfile> otherAdmins(String actorId) {
        return users.findUnlockedByRole(Role.ADMIN).stream()
                .filter(admin -> !admin.getUserId().value().equals(actorId))
                .toList();
    }

    private void deleteLogin(String userId) {
        try {
            identityAccounts.delete(userId);
        } catch (RuntimeException e) {
            // The request already fails; the orphan login has no profile and no role outside Keycloak.
            log.warn("event=staff_account_cleanup_failed userId={} error={}", userId, e.getClass().getSimpleName());
        }
    }
}
