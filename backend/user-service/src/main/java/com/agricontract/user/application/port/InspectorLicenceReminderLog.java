package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.vo.LicenceReminderStage;

import java.time.Instant;

// Which licence reminders were sent (V14 inspector_licence_reminder). Must run inside the transaction of the outbox row.
public interface InspectorLicenceReminderLog {

    // True when this (inspector, expiry, stage) was not sent before and is now recorded; false when it already was.
    boolean record(String inspectorUserId, Instant expiresAt, LicenceReminderStage stage, Instant sentAt);
}
