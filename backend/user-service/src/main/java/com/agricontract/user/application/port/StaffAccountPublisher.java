package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.StaffAccountAction;

import java.time.Instant;
import java.util.List;

/**
 * Writes user.staff_account_changed and, for CREATED / LOCKED / UNLOCKED, notification.staff_account_changed_requested
 * to the outbox (design §13). Must run inside the transaction that made the change.
 */
public interface StaffAccountPublisher {

    /**
     * account: read after the change. reason: null for CREATED. otherAdmins: the mail recipients, every unlocked ADMIN
     * except the actor; only those with a proven email are mailed, and no command is written when none is left.
     */
    void staffAccountChanged(UserProfile account, StaffAccountAction action, String actorUserId, String reason,
                             Instant occurredAt, List<UserProfile> otherAdmins);
}
