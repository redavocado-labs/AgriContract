package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.InspectorLicenceReminderLog;
import com.agricontract.user.application.port.InspectorLicenceReminderPublisher;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Tells the INSPECTOR and every unlocked OPERATOR 7 and 2 days before an INSPECTOR licence expires (design §13, answer
 * on #875 of 22/12/2026), so the inspector pool does not shrink unnoticed. A locked INSPECTOR gets no reminder. Each
 * inspector is handled in its own transaction: the row is read again under lock, the reminder recorded once per
 * (inspector, expiry, stage) and the command written to the outbox together, so a new expiry gets its own reminders and
 * a rerun never sends one twice.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SendInspectorLicenceRemindersUseCaseImpl implements SendInspectorLicenceRemindersUseCase {

    private final UserProfileRepository users;
    private final InspectorLicenceReminderLog reminders;
    private final InspectorLicenceReminderPublisher publisher;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public int execute() {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        int sent = 0;
        for (UserProfile listed : users.findInspectorLicencesExpiring(now,
                now.plus(LicenceReminderStage.DAYS_7.before()))) {
            if (transactions.inTransaction(() -> remind(listed.getUserId(), now))) {
                sent++;
            }
        }
        return sent;
    }

    private boolean remind(UserId inspectorId, Instant now) {
        Optional<UserProfile> current = users.findByIdForUpdate(inspectorId)
                .filter(p -> p.getRole() == Role.INSPECTOR && !p.isStaffLocked() && p.isInspectorLicenceRecorded()
                        && p.getAuthorizationExpiresAt() != null);
        if (current.isEmpty()) {
            return false;
        }
        UserProfile inspector = current.get();
        Instant expiresAt = inspector.getAuthorizationExpiresAt();
        LicenceReminderStage stage = LicenceReminderStage.dueFor(Duration.between(now, expiresAt));
        if (stage == null) {
            return false;
        }
        List<UserProfile> recipients = new ArrayList<>();
        if (inspector.verifiedContactEmail() != null) {
            recipients.add(inspector);
        }
        users.findUnlockedByRole(Role.OPERATOR).stream()
                .filter(operator -> operator.verifiedContactEmail() != null)
                .forEach(recipients::add);
        if (recipients.isEmpty()) {
            // The contract needs at least one recipient; not recorded, so the next run tries again.
            log.warn("event=inspector_licence_reminder_skipped userId={} stage={} reason=no_recipient_with_verified_email",
                    inspectorId.value(), stage);
            return false;
        }
        if (!reminders.record(inspectorId.value(), expiresAt, stage, now)) {
            return false;
        }
        publisher.reminderDue(inspector, stage, recipients, now);
        log.info("event=inspector_licence_reminder_sent userId={} stage={} expiresAt={} recipients={}",
                inspectorId.value(), stage, expiresAt, recipients.size());
        return true;
    }
}
