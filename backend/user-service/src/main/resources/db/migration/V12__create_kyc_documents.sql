-- KYC documents (#748, supplementary-services-api.yaml uploadMyKycDocument .. downloadKycDocument). Additive only.

-- One row per uploaded document; document_id is the file-service fileId of its bytes. A removed document keeps its
-- row (deleted_at), so its Idempotency-Key is never answered with another file. At most 10 rows without deleted_at
-- per user, checked by the upload under the profile row lock.
CREATE TABLE kyc_document
(
    document_id     CHAR(36)     NOT NULL,
    user_id         VARCHAR(255) NOT NULL,
    type            VARCHAR(30)  NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    content_type    VARCHAR(100) NOT NULL,
    size_bytes      BIGINT       NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    uploaded_at     DATETIME(6)  NOT NULL,
    scanned_at      DATETIME(6)  NULL,
    failure_reason  VARCHAR(500) NULL,
    deleted_at      DATETIME(6)  NULL,

    PRIMARY KEY (document_id),
    -- one document per user and Idempotency-Key: a repeat answers the recorded one
    UNIQUE KEY uk_kyc_document_user_key (user_id, idempotency_key),
    INDEX idx_kyc_document_user (user_id, deleted_at, uploaded_at),
    CONSTRAINT chk_kyc_document_type CHECK (type IN ('BUSINESS_LICENSE', 'AUTHORIZATION_LETTER', 'OTHER')),
    CONSTRAINT chk_kyc_document_status CHECK (status IN ('PROCESSING', 'READY', 'FAILED')),
    CONSTRAINT chk_kyc_document_content_type
        CHECK (content_type IN ('image/jpeg', 'image/png', 'application/pdf'))
);

-- Every consumed file.ready / file.failed, keyed by the envelope eventId: the durable dedup, and the scan result of a
-- file that file-service scanned before the upload recorded it in kyc_document. Same table as product-service's
-- (V14 there). Events of other services' files are kept too: they cannot be told apart when they arrive.
CREATE TABLE processed_file_events
(
    event_id       VARCHAR(36)  NOT NULL,
    event_type     VARCHAR(20)  NOT NULL,
    file_id        CHAR(36)     NOT NULL,
    -- file.failed's reason; NULL for file.ready
    failure_reason VARCHAR(500) NULL,
    processed_at   DATETIME(6)  NOT NULL,

    PRIMARY KEY (event_id),
    INDEX idx_processed_file_events_file (file_id, processed_at)
);

-- resubmitMyKyc by Idempotency-Key: a repeat of the same key is answered 204 again.
CREATE TABLE kyc_resubmission
(
    user_id         VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    resubmitted_at  DATETIME(6)  NOT NULL,

    PRIMARY KEY (user_id, idempotency_key)
);
