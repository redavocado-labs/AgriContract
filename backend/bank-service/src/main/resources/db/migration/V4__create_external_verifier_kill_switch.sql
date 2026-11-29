CREATE TABLE system_lock (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    status ENUM('ACTIVE', 'RELEASED') NOT NULL,
    reason MEDIUMTEXT,
    locked_at DATETIME(6),
    released_at DATETIME(6),
    lock_nonce CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    unlock_nonce CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    active_flag TINYINT GENERATED ALWAYS AS (IF(status = 'ACTIVE', 1, NULL)) STORED,
    UNIQUE KEY uq_system_lock_active (active_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- A permanent row for transaction-scoped locking, even before the first emergency lock.
INSERT INTO system_lock (id, status) VALUES (1, 'RELEASED');

CREATE TABLE verifier_nonce (
    nonce CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    action ENUM('LOCK', 'UNLOCK') NOT NULL,
    received_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE verifier_public_key (
    key_id CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    public_key VARBINARY(256) NOT NULL,
    verifier_org_id VARCHAR(255) NOT NULL,
    registered_at DATETIME(6) NOT NULL,
    rotation_signed_by_old_key BOOLEAN
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
