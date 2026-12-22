package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.OrganizationReviewsOfLockedStaff;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.LastAdminProtectedException;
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
import java.util.NoSuchElementException;

/**
 * ADMIN locks or unlocks a staff account (user-service design §13, D141). One transaction holds the account row (and,
 * for an ADMIN, every ADMIN row) while the profile, the idempotency record and the outbox rows are written; Keycloak
 * is called last, still inside it, so a Keycloak failure rolls everything back. A commit failing after Keycloak
 * answered leaves the login disabled but the profile unlocked: the ADMIN repeats the request, and Keycloak disable
 * and enable are idempotent. Already locked (or already unlocked) is a no-op that publishes nothing. Right after
 * Keycloak, the gateway's denylist entry is written on lock and deleted on unlock (D162), so it follows Keycloak's
 * state in the same failure cases; a denylist failure never fails the request. The organization review proposals of
 * the locked account that wait for a second OPERATOR are cancelled with PROPOSER_LOCKED in the same transaction
 * (design §13.1, #836).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LockStaffAccountUseCaseImpl implements LockStaffAccountUseCase {
    static final String LOCK = "LOCK_STAFF_ACCOUNT";
    static final String UNLOCK = "UNLOCK_STAFF_ACCOUNT";

    private final UserProfileRepository users;
    private final IdentityAccounts identityAccounts;
    private final IdempotencyStore idempotency;
    private final StaffAccountPublisher publisher;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final LockedStaffDenylist denylist;
    private final OrganizationReviewsOfLockedStaff organizationReviews;

    @Override
    public StaffAccountResponse lock(StaffLockCommand command) {
        return transactions.inTransaction(() -> {
            ActingStaff.requireUnlocked(users, command.actorId());
            boolean replay = claim(command, LOCK);
            // The role never changes (design §13), so reading it without a lock is safe. Locking every ADMIN row
            // before the target keeps two ADMINs locking each other from both passing the last-ADMIN check.
            List<UserProfile> admins = isAdmin(command.targetUserId()) ? users.findAdminsForUpdate() : List.of();
            UserProfile account = loadStaffForUpdate(command.targetUserId());
            if (replay) {
                return StaffAccountResponse.from(account);
            }
            Instant now = now();
            if (!account.lockStaff(command.actorId(), now)) {
                return StaffAccountResponse.from(account);
            }
            if (account.getRole() == Role.ADMIN && admins.stream()
                    .noneMatch(a -> !a.isStaffLocked() && !a.getUserId().equals(account.getUserId()))) {
                throw new LastAdminProtectedException();
            }
            UserProfile saved = users.update(account);
            // design §13.1: the organization review steps this account proposed stop waiting for a checker (#836).
            organizationReviews.cancelProposals(command.targetUserId(), command.actorId(), now);
            publisher.staffAccountChanged(saved, StaffAccountAction.LOCKED, command.actorId(),
                    command.reason().trim(), now, otherAdmins(command.actorId()));
            identityAccounts.disableAndLogout(command.targetUserId());
            // D162: the gateway refuses the access token the account may still hold (best effort, never throws).
            denylist.add(command.targetUserId());
            log.info("event=staff_account_locked userId={} role={} actor={}", command.targetUserId(),
                    account.getRole(), command.actorId());
            return StaffAccountResponse.from(saved);
        });
    }

    @Override
    public StaffAccountResponse unlock(StaffLockCommand command) {
        return transactions.inTransaction(() -> {
            ActingStaff.requireUnlocked(users, command.actorId());
            boolean replay = claim(command, UNLOCK);
            UserProfile account = loadStaffForUpdate(command.targetUserId());
            if (replay || !account.unlockStaff()) {
                return StaffAccountResponse.from(account);
            }
            UserProfile saved = users.update(account);
            publisher.staffAccountChanged(saved, StaffAccountAction.UNLOCKED, command.actorId(),
                    command.reason().trim(), now(), otherAdmins(command.actorId()));
            identityAccounts.enable(command.targetUserId());
            denylist.remove(command.targetUserId());
            log.info("event=staff_account_unlocked userId={} role={} actor={}", command.targetUserId(),
                    account.getRole(), command.actorId());
            return StaffAccountResponse.from(saved);
        });
    }

    // True for a replay of a request already done.
    private boolean claim(StaffLockCommand command, String operation) {
        IdempotencyStore.Outcome outcome = idempotency.claim(command.actorId(), operation, command.idempotencyKey(),
                RequestFingerprint.of(command.targetUserId(), command.reason().trim()));
        if (outcome == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        return outcome == IdempotencyStore.Outcome.REPLAY;
    }

    private boolean isAdmin(String userId) {
        return users.findById(new UserId(userId)).map(p -> p.getRole() == Role.ADMIN).orElse(false);
    }

    // BUYER and SELLER accounts are not staff accounts: 404 like an unknown user.
    private UserProfile loadStaffForUpdate(String userId) {
        return users.findByIdForUpdate(new UserId(userId))
                .filter(p -> p.getRole().isStaff())
                .orElseThrow(() -> new NoSuchElementException("Staff account not found: " + userId));
    }

    private List<UserProfile> otherAdmins(String actorId) {
        return users.findUnlockedByRole(Role.ADMIN).stream()
                .filter(admin -> !admin.getUserId().value().equals(actorId))
                .toList();
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
