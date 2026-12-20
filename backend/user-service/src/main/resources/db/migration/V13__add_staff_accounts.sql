-- #875, user-service design §13 (D141): ADMIN creates and locks staff accounts.

-- Set while an ADMIN has a staff account locked; NULL otherwise. Separate from locked_until, the reputation lock of a
-- trading account. A locked account fails getInternalUserInfo and leaves the inspector pool at once.
ALTER TABLE user_profiles
    ADD COLUMN staff_locked_at DATETIME(6) NULL;

-- searchAccounts filters by role (staff list by role, empty q).
CREATE INDEX idx_user_profiles_role ON user_profiles (role);

-- Idempotency-Key per actor and operation (createStaffAccount, lockStaffAccount, unlockStaffAccount), as in
-- contract-service. request_hash = SHA-256 of the request content; the same key with another request is refused.
-- Written in the command's own transaction, so a failed command leaves no row. result_ref: the account a replay
-- returns. Rows are kept.
CREATE TABLE idempotency_record (
    actor_id        VARCHAR(255) NOT NULL,
    operation       VARCHAR(64)  NOT NULL,
    idempotency_key CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash    CHAR(64)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_ref      VARCHAR(255) NULL,
    created_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (actor_id, operation, idempotency_key),
    CONSTRAINT chk_idempotency_request_hash CHECK (request_hash REGEXP '^[a-f0-9]{64}$')
);
