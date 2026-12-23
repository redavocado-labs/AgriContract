package com.agricontract.user.application.service;

import com.agricontract.user.domain.exception.StaffAccountLockedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;

/**
 * A locked staff member keeps a valid access token for up to 5 minutes after the lock (design §13). The gateway
 * denylist (D162) is best effort, so every staff write checks its own actor too, inside its transaction: a locked actor
 * gets 403 STAFF_ACCOUNT_LOCKED and nothing changes. An actor without a profile is not a locked staff account.
 */
public final class ActingStaff {

    private ActingStaff() {
    }

    public static void requireUnlocked(UserProfileRepository users, String actorId) {
        if (users.findById(new UserId(actorId)).filter(UserProfile::isStaffLocked).isPresent()) {
            throw new StaffAccountLockedException(actorId);
        }
    }

    /**
     * Like {@link #requireUnlocked}, but holds the actor's row until the transaction ends, so a lock of this actor
     * waits for the step to commit and then sees what it wrote (design §13.1, PROPOSER_LOCKED). Call it first in the
     * transaction: an unlocked read of the same row earlier leaves Hibernate with a stale version.
     */
    public static void requireUnlockedForUpdate(UserProfileRepository users, String actorId) {
        if (users.findByIdForUpdate(new UserId(actorId)).filter(UserProfile::isStaffLocked).isPresent()) {
            throw new StaffAccountLockedException(actorId);
        }
    }
}
