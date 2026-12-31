-- Phone verification on the onboarding page and account recovery (#876, D141, user-service-phase2-design.md §14). Additive only.

-- verified_phone is set only after the user confirms an SMS code. The unique key gives each phone exactly one account,
-- so recovery by phone finds one account. NULLs do not collide: accounts registered before D141 keep working without
-- a verified phone. phone (V1) stays the free-form contact number shown on the profile.
ALTER TABLE user_profiles
    ADD COLUMN verified_phone    VARCHAR(15) NULL,
    ADD COLUMN phone_verified_at DATETIME(6) NULL,
    ADD CONSTRAINT uk_user_profiles_verified_phone UNIQUE (verified_phone);

-- At most one pending code per user. The phone is verified before the profile exists (onboarding), so the row is keyed
-- by the Keycloak subject, not by a profile. verified_at is set by a right code; register then copies the phone onto
-- the profile and deletes the row. code_hash is HMAC-SHA256(code, pepper) in hex; the plain code is never stored.
CREATE TABLE phone_verification_challenge (
    user_id       VARCHAR(255) NOT NULL,
    phone         VARCHAR(15)  NOT NULL,
    code_hash     CHAR(64)     NOT NULL,
    sent_at       DATETIME(6)  NOT NULL,
    expires_at    DATETIME(6)  NOT NULL,
    attempts_left INT          NOT NULL,
    verified_at   DATETIME(6)  NULL,
    PRIMARY KEY (user_id)
);

-- Recovery by the verified phone: the SMS code of an account, replaced by the next one. Same rules as above.
CREATE TABLE phone_recovery_challenge (
    user_id       VARCHAR(255) NOT NULL,
    phone         VARCHAR(15)  NOT NULL,
    code_hash     CHAR(64)     NOT NULL,
    sent_at       DATETIME(6)  NOT NULL,
    expires_at    DATETIME(6)  NOT NULL,
    attempts_left INT          NOT NULL,
    PRIMARY KEY (user_id)
);

-- After the right SMS code: the new email, waiting for the code sent to it. One per account.
CREATE TABLE recovery_email_ticket (
    user_id       VARCHAR(255) NOT NULL,
    ticket_id     CHAR(36)     NOT NULL,
    phone         VARCHAR(15)  NOT NULL,
    new_email     VARCHAR(254) NOT NULL,
    code_hash     CHAR(64)     NOT NULL,
    expires_at    DATETIME(6)  NOT NULL,
    attempts_left INT          NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT uk_recovery_email_ticket UNIQUE (ticket_id)
);

-- Recovery by identity papers. user_id is NULL when nothing matched the old email or phone. pending_user_id lets one
-- account have one request WAITING or OBJECTED at a time; requests only SUBMITTED do not block each other, so a stranger
-- cannot keep the owner from asking. objection_token_hash is SHA-256 of the "Not me" token; the token is only mailed.
CREATE TABLE account_recovery_request (
    request_id                    CHAR(36)     NOT NULL,
    user_id                       VARCHAR(255) NULL,
    status                        VARCHAR(16)  NOT NULL,
    account_email_or_phone        VARCHAR(254) NOT NULL,
    full_name                     VARCHAR(120) NOT NULL,
    id_number                     CHAR(12)     NOT NULL,
    new_email                     VARCHAR(254) NOT NULL,
    new_phone                     VARCHAR(15)  NOT NULL,
    id_document_file_id           VARCHAR(64)  NOT NULL,
    business_registration_file_id VARCHAR(64)  NULL,
    submitted_at                  DATETIME(6)  NOT NULL,
    wait_until                    DATETIME(6)  NULL,
    objection_token_hash          CHAR(64)     NULL,
    decided_by                    VARCHAR(255) NULL,
    closed_at                     DATETIME(6)  NULL,
    pending_user_id               VARCHAR(255) AS (IF(status IN ('WAITING', 'OBJECTED'), user_id, NULL)) STORED,
    PRIMARY KEY (request_id),
    CONSTRAINT uk_account_recovery_pending UNIQUE (pending_user_id),
    INDEX idx_account_recovery_status (status, submitted_at)
);

-- Append-only: every OPERATOR decision with its reason, which carries the result of the call to the old phone (D171).
CREATE TABLE account_recovery_decision (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    request_id  CHAR(36)      NOT NULL,
    operator_id VARCHAR(255)  NOT NULL,
    decision    VARCHAR(8)    NOT NULL,
    reason      VARCHAR(1000) NOT NULL,
    decided_at  DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_account_recovery_decision FOREIGN KEY (request_id) REFERENCES account_recovery_request (request_id)
);
