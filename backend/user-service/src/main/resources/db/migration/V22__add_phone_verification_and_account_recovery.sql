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

-- Phones that asked for a recovery code (D187): the public step only inserts here and answers; a job looks the phone up,
-- texts the code and deletes the row. The phone is not unique, so an insert never waits for a row the job is handling.
CREATE TABLE phone_recovery_start (
    id    BIGINT      NOT NULL AUTO_INCREMENT,
    phone VARCHAR(15) NOT NULL,
    PRIMARY KEY (id)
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

-- Recovery codes sent today (D183), at most 5: subject is a userId (scope ACCOUNT, recovery by phone) or a phone number
-- (scope PHONE, the new phone of a papers request); sent_on is the Vietnam date. Kept apart from the codes, so a code
-- that is replaced, used or expired still counts.
CREATE TABLE recovery_sms_count (
    scope   VARCHAR(8)   NOT NULL,
    subject VARCHAR(255) NOT NULL,
    sent_on DATE         NOT NULL,
    sent    INT          NOT NULL,
    PRIMARY KEY (scope, subject, sent_on)
);

-- The new email and phone of a papers request, each with its own code (D182). expires_at is the end of the codes, then
-- after both were right (confirmed_at) the end of the hour in which one request may use the ticket; using it deletes it.
CREATE TABLE recovery_contact_ticket (
    ticket_id       CHAR(36)     NOT NULL,
    new_email       VARCHAR(254) NOT NULL,
    new_phone       VARCHAR(15)  NOT NULL,
    email_code_hash CHAR(64)     NOT NULL,
    phone_code_hash CHAR(64)     NOT NULL,
    sent_at         DATETIME(6)  NOT NULL,
    expires_at      DATETIME(6)  NOT NULL,
    attempts_left   INT          NOT NULL,
    confirmed_at    DATETIME(6)  NULL,
    PRIMARY KEY (ticket_id),
    INDEX idx_recovery_contact_phone (new_phone),
    INDEX idx_recovery_contact_email (new_email)
);

-- Recovery by identity papers. user_id is NULL when nothing matched the old email or phone. pending_user_id lets one
-- account have one request WAITING or OBJECTED at a time; requests only SUBMITTED do not block each other, so a stranger
-- cannot keep the owner from asking. system_close_reason is set when the system, not an OPERATOR, rejected the request
-- (RECOVERED_BY_PHONE, CONTACT_TAKEN); decided_by is then NULL. old_phone is the verified phone of the account when
-- the request left SUBMITTED, because completing the request replaces it on the profile. objection_token_hash is SHA-256 of the
-- "Not me" token; the token is only mailed.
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
    system_close_reason           VARCHAR(20)  NULL,
    old_phone                     VARCHAR(15)  NULL,
    pending_user_id               VARCHAR(255) AS (IF(status IN ('WAITING', 'OBJECTED'), user_id, NULL)) STORED,
    PRIMARY KEY (request_id),
    CONSTRAINT uk_account_recovery_pending UNIQUE (pending_user_id),
    INDEX idx_account_recovery_status (status, submitted_at),
    INDEX idx_account_recovery_user (user_id)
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
