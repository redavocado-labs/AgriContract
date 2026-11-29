-- UC12 Operator review of plots (design §2.3c, D104, issue #142). Additive only.
--
-- A review is opened for a plot that overlaps or duplicates another seller's plot, or that the forest baseline
-- marked HIGH_RISK/INCONCLUSIVE. Each plot has at most one open review (OPEN/NEEDS_EVIDENCE): a new reason is added
-- to it. The outcomes are labels for buyers; nothing here blocks a plot or a listing.

-- deletePlot (D113): soft delete. The row stays for its history (reviews, checks, listing copies); a deleted plot
-- leaves "My plots", is not compared for overlap and cannot back a new listing.
ALTER TABLE plot_registry_entry
    ADD COLUMN deleted_at DATETIME(6) NULL;

CREATE TABLE plot_review
(
    review_id         CHAR(36)     NOT NULL,
    registry_entry_id VARCHAR(255) NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    opened_at         DATETIME(6)  NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,
    -- set only while the review is open, so the unique key allows one open review per plot and any number of
    -- closed ones
    open_registry_entry_id VARCHAR(255) GENERATED ALWAYS AS
        (CASE WHEN status IN ('OPEN', 'NEEDS_EVIDENCE') THEN registry_entry_id END) STORED,

    PRIMARY KEY (review_id),
    UNIQUE KEY uk_plot_review_open_entry (open_registry_entry_id),
    -- listPlotReviews: by status, oldest opened first
    INDEX idx_plot_review_status_opened (status, opened_at, review_id),
    INDEX idx_plot_review_entry (registry_entry_id, opened_at),
    CONSTRAINT fk_plot_review_entry FOREIGN KEY (registry_entry_id) REFERENCES plot_registry_entry (registry_entry_id),
    CONSTRAINT chk_plot_review_status CHECK (status IN ('OPEN', 'NEEDS_EVIDENCE', 'ACCEPTED', 'RISK_CONFIRMED'))
);

CREATE TABLE plot_review_reason
(
    review_id VARCHAR(36) NOT NULL,
    reason    VARCHAR(20) NOT NULL,

    PRIMARY KEY (review_id, reason),
    CONSTRAINT fk_plot_review_reason_review FOREIGN KEY (review_id) REFERENCES plot_review (review_id),
    CONSTRAINT chk_plot_review_reason CHECK (reason IN ('OVERLAP', 'DUPLICATE', 'FOREST_RISK', 'PROVINCE_MISMATCH'))
);

-- The other seller's plot behind an OVERLAP/DUPLICATE reason: intersection area as a share of the smaller plot
-- (100 for an identical shape and for two points closer than the point distance).
CREATE TABLE plot_review_overlap
(
    review_id               VARCHAR(36)   NOT NULL,
    other_registry_entry_id VARCHAR(255)  NOT NULL,
    overlap_percent         DECIMAL(5, 2) NOT NULL,

    PRIMARY KEY (review_id, other_registry_entry_id),
    CONSTRAINT fk_plot_review_overlap_review FOREIGN KEY (review_id) REFERENCES plot_review (review_id),
    CONSTRAINT fk_plot_review_overlap_other
        FOREIGN KEY (other_registry_entry_id) REFERENCES plot_registry_entry (registry_entry_id),
    CONSTRAINT chk_plot_review_overlap_percent CHECK (overlap_percent >= 0 AND overlap_percent <= 100)
);

-- Append-only: every Operator decision with the Idempotency-Key it came with. The key is unique per Operator and
-- recorded in the same transaction as the decision, so a key exists exactly when its decision committed.
CREATE TABLE plot_review_decision
(
    decision_id         BIGINT        NOT NULL AUTO_INCREMENT,
    review_id           VARCHAR(36)   NOT NULL,
    decision            VARCHAR(20)   NOT NULL,
    note                VARCHAR(1000) NOT NULL,
    operator_id         VARCHAR(255)  NOT NULL,
    idempotency_key     VARCHAR(255)  NOT NULL,
    request_fingerprint CHAR(64)      NOT NULL,
    decided_at          DATETIME(6)   NOT NULL,

    PRIMARY KEY (decision_id),
    UNIQUE KEY uk_plot_review_decision_operator_key (operator_id, idempotency_key),
    INDEX idx_plot_review_decision_review (review_id, decided_at),
    CONSTRAINT fk_plot_review_decision_review FOREIGN KEY (review_id) REFERENCES plot_review (review_id),
    CONSTRAINT chk_plot_review_decision CHECK (decision IN ('ACCEPT', 'CONFIRM_RISK', 'REQUEST_EVIDENCE'))
);
