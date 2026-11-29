CREATE TABLE level2_inspector_allowlist (
    organisation_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    name VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_ci NOT NULL UNIQUE,
    request_email VARCHAR(254) NOT NULL,
    certificate_number VARCHAR(100) NOT NULL,
    lookup_source VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    added_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT chk_l2_lookup_source CHECK (lookup_source IN ('BOA_VIAS','IAF_CERTSEARCH','ILAC'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE level2_allowlist_idempotency (
    actor_id VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    response_json JSON NULL,
    PRIMARY KEY (actor_id, idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
