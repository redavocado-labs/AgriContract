package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.user.application.usecase.SendInspectorLicenceRemindersUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// INSPECTOR licence reminders 7 and 2 days before expiry (design §13). Hourly is enough for a day-sized window.
@Component
@ConditionalOnProperty(name = "user.inspector-licence-reminder.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class InspectorLicenceReminderJob {
    private final SendInspectorLicenceRemindersUseCase reminders;

    @Scheduled(fixedDelayString = "${user.inspector-licence-reminder.interval-ms:3600000}",
            initialDelayString = "${user.inspector-licence-reminder.initial-delay-ms:60000}")
    public void run() {
        int sent = reminders.execute();
        if (sent > 0) {
            log.info("event=inspector_licence_reminder_run sent={}", sent);
        }
    }
}
