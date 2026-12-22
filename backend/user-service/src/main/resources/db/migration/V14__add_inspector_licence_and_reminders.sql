-- #875, user-service design §13 (D141): OPERATOR enters the INSPECTOR licence expiry; reminders before it expires.

-- When an OPERATOR last entered the licence. NULL = never entered: the INSPECTOR is not assignable yet. It cannot be
-- told from authorization_expires_at, where NULL is also a licence with no expiry.
ALTER TABLE user_profiles
    ADD COLUMN inspector_licence_recorded_at DATETIME(6) NULL;

-- INSPECTOR rows from before this column (the demo seed's inspector1 and inspector2) count as recorded with their
-- current expiry, so Level 1.5 assignment keeps working (answer on #875, 22/12/2026).
UPDATE user_profiles
SET inspector_licence_recorded_at = CURRENT_TIMESTAMP(6)
WHERE role = 'INSPECTOR';

-- One row per reminder sent: an inspector, the expiry it was about and the stage (DAYS_7, DAYS_2). A new expiry gets
-- its own reminders; the job never sends the same one twice. Written with the outbox row, in one transaction.
CREATE TABLE inspector_licence_reminder (
    inspector_user_id VARCHAR(255) NOT NULL,
    expires_at        DATETIME(6)  NOT NULL,
    stage             VARCHAR(16)  NOT NULL,
    sent_at           DATETIME(6)  NOT NULL,
    PRIMARY KEY (inspector_user_id, expires_at, stage),
    CONSTRAINT chk_inspector_licence_reminder_stage CHECK (stage IN ('DAYS_7', 'DAYS_2'))
);
