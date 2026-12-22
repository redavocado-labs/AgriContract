package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;

import java.time.Instant;
import java.util.List;

/**
 * notification.inspector_licence_reminder_requested to the outbox (notification-commands.yaml, design §13). recipients:
 * the INSPECTOR and every unlocked OPERATOR, each with a proven email; at least one. Must run inside the transaction
 * that records the reminder.
 */
public interface InspectorLicenceReminderPublisher {
    void reminderDue(UserProfile inspector, LicenceReminderStage stage, List<UserProfile> recipients, Instant occurredAt);
}
