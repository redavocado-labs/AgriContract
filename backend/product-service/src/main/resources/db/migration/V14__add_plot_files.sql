-- UC10 cadastral extract (design §2.3c, D104, issue #723). Additive only.
--
-- Every file a seller sends for a plot is kept in plot_file, whatever its scan result: the history the contract asks
-- for. The plot row only names the extract in force (cadastral_extract_file_id, the newest READY one) and the scan
-- status of the latest upload (cadastral_extract_status), so a new upload never replaces the extract in force until
-- file-service has scanned it READY. UC11 field photos (#724) reuse plot_file with their own kind.
ALTER TABLE plot_registry_entry
    ADD COLUMN cadastral_extract_file_id CHAR(36)    NULL,
    ADD COLUMN cadastral_extract_status  VARCHAR(20) NULL,
    ADD CONSTRAINT chk_plot_registry_cadastral_status
        CHECK (cadastral_extract_status IN ('PENDING_SCAN', 'ACCEPTED', 'REJECTED'));

CREATE TABLE plot_file
(
    file_id           CHAR(36)     NOT NULL,
    registry_entry_id VARCHAR(255) NOT NULL,
    kind              VARCHAR(30)  NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    uploaded_by       VARCHAR(255) NOT NULL,
    idempotency_key   VARCHAR(255) NOT NULL,
    content_type      VARCHAR(100) NOT NULL,
    file_size         BIGINT       NOT NULL,
    uploaded_at       DATETIME(6)  NOT NULL,
    scanned_at        DATETIME(6)  NULL,
    failure_reason    VARCHAR(500) NULL,

    PRIMARY KEY (file_id),
    -- one file per seller and Idempotency-Key: a repeat returns the stored answer
    UNIQUE KEY uk_plot_file_uploader_key (uploaded_by, idempotency_key, kind),
    INDEX idx_plot_file_entry (registry_entry_id, kind, uploaded_at),
    CONSTRAINT fk_plot_file_entry FOREIGN KEY (registry_entry_id) REFERENCES plot_registry_entry (registry_entry_id),
    CONSTRAINT chk_plot_file_kind CHECK (kind IN ('CADASTRAL_EXTRACT')),
    CONSTRAINT chk_plot_file_status CHECK (status IN ('PENDING_SCAN', 'READY', 'FAILED'))
);

-- Every consumed file.ready / file.failed, keyed by the envelope eventId: the durable dedup, and the scan result of a
-- file that file-service scanned before the upload recorded it in plot_file (the scan can finish between
-- file-service's answer and product-service's insert). The upload applies that result when it records the file.
-- Events of files that never become plot files (other services' files) are kept too; product-service cannot tell them
-- apart when they arrive.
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
