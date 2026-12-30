package com.agricontract.user.application.usecase;

import lombok.extern.slf4j.Slf4j;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.application.dto.ApplyLockChangeCommand;
import com.agricontract.user.application.dto.LockChangeOutcome;
import com.agricontract.user.application.port.LockChangePublisher;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.LockAction;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Lock projection (user-service-phase2-design.md §2.2). reputation-service decides; this only follows its latest
 * revision. The revision check and the write are one UPDATE, so two deliveries racing cannot both apply, and an
 * older revision stays ignored after a restart because the revision is stored, not kept in memory.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplyLockChangeUseCaseImpl implements ApplyLockChangeUseCase {
    private final UserProfileRepository userProfileRepository;
    private final OrganizationRepository organizationRepository;
    private final LockChangePublisher lockChangePublisher;
    private final TransactionRunner transactionRunner;

    @Override
    public LockChangeOutcome execute(ApplyLockChangeCommand command) {
        // The projection update and its notification command (outbox row) commit together.
        return transactionRunner.inTransaction(() -> apply(command));
    }

    private LockChangeOutcome apply(ApplyLockChangeCommand command) {
        // User row first, organization row second: the order of OrganizationMemberActions. The other way round, a lock
        // event and an action of the same member can deadlock.
        UserId userId = new UserId(command.userId());
        boolean applied = command.action() == LockAction.LOCKED
                ? userProfileRepository.applyLock(userId, command.until(), command.lockRevision())
                : userProfileRepository.applyUnlock(userId, command.until(), command.lockRevision());
        // D132: the lock is the organization's, so it is applied also when the user's revision is stale or the user is
        // unknown. The user projection stays, since contract-service and product-service still read the lock per user.
        if (command.organizationId() != null && !organizationRepository.applyLockChange(command.organizationId(),
                command.until(), command.lockRevision())) {
            log.warn("event=organization_lock_not_applied organizationId={} lockRevision={} reason=stale_or_unknown",
                    command.organizationId(), command.lockRevision());
        }
        if (!applied) {
            return userProfileRepository.existsById(userId) ? LockChangeOutcome.STALE : LockChangeOutcome.UNKNOWN_USER;
        }

        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("Profile vanished after lock update: " + userId.value()));
        lockChangePublisher.lockChanged(profile, command);
        return LockChangeOutcome.APPLIED;
    }
}
