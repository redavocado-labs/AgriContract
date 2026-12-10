-- D147 (design §11.3, §3.1): in-app notifications, email preferences, and the log status
-- SKIPPED_BY_PREFERENCE. Additive: no Phase 1 or Phase 2 row changes.

-- 'SKIPPED_BY_PREFERENCE' is 21 characters, one more than VARCHAR(20) holds.
ALTER TABLE notification_logs MODIFY COLUMN status VARCHAR(30) NOT NULL;

-- One row per (command, recipient account, notification type), written in the same
-- transaction as the notification_logs row. Never deleted in Phase 2.
CREATE TABLE in_app_notification (
    notification_id   CHAR(36)     NOT NULL,
    recipient_user_id VARCHAR(255) NOT NULL,
    notification_type VARCHAR(100) NOT NULL,
    event_id          VARCHAR(36)  NOT NULL,
    contract_id       CHAR(36)     NULL,
    milestone_id      CHAR(36)     NULL,
    created_at        DATETIME(6)  NOT NULL,
    read_at           DATETIME(6)  NULL,
    PRIMARY KEY (notification_id),
    UNIQUE KEY uq_in_app_event_user_type (event_id, recipient_user_id, notification_type),
    -- listMyNotifications, newest first.
    KEY ix_in_app_user_created (recipient_user_id, created_at, notification_id),
    -- unreadCount: MySQL has no partial index, so read_at is the second column.
    KEY ix_in_app_user_unread (recipient_user_id, read_at)
);

-- No row: every group on.
CREATE TABLE notification_preference (
    user_id        VARCHAR(255) NOT NULL,
    email_contract BOOLEAN      NOT NULL DEFAULT TRUE,
    email_delivery BOOLEAN      NOT NULL DEFAULT TRUE,
    email_dispute  BOOLEAN      NOT NULL DEFAULT TRUE,
    email_money    BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (user_id)
);
