-- UC12 Operator review of plots (design §2.3c, D104, issue #142) and plot edit/delete (D111, D113). Additive, except
-- that the V6 household key is replaced by one over live plots (design §2.3c D113).
--
-- A review is opened for a plot that overlaps or duplicates another seller's plot, or that the forest baseline
-- marked HIGH_RISK/INCONCLUSIVE. Each plot has at most one open review (OPEN/NEEDS_EVIDENCE): a new reason is added
-- to it. The outcomes are labels for buyers; nothing here blocks a plot or a listing.

-- deletePlot (D113): soft delete. The row stays for its history (reviews, checks, listing copies); a deleted plot
-- leaves "My plots", is not compared for overlap and cannot back a new listing.
ALTER TABLE plot_registry_entry
    ADD COLUMN deleted_at DATETIME(6) NULL;

-- A deleted plot frees its household label (D113): the V6 key over every row is replaced by one over live plots.
-- active_household_label is NULL once the plot is deleted, and a unique key allows any number of NULLs. Same
-- collation as household_label, so "Hồ" and "Hổ" stay two households.
ALTER TABLE plot_registry_entry
    ADD COLUMN active_household_label VARCHAR(255) COLLATE utf8mb4_0900_as_cs GENERATED ALWAYS AS
        (CASE WHEN deleted_at IS NULL THEN household_label END) STORED,
    ADD UNIQUE KEY uk_plot_registry_seller_active_household (seller_id, active_household_label),
    DROP INDEX uk_plot_registry_seller_household;

-- Idempotency-Key of registerPlot and updatePlot (D113): one key space per seller across both operations. Only the
-- first successful answer is stored, in the transaction of its plot writes, so a key exists exactly when they
-- committed and a refused request leaves the key free. A repeat returns the stored status and body as they were.
CREATE TABLE plot_write_key
(
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    seller_id           VARCHAR(255) NOT NULL,
    idempotency_key     VARCHAR(255) NOT NULL,
    operation           VARCHAR(20)  NOT NULL,
    -- the plot of an updatePlot; NULL for registerPlot
    registry_entry_id   VARCHAR(255) NULL,
    -- SHA-256 of the operation, the target plot and the request body
    request_fingerprint CHAR(64)     NOT NULL,
    response_status     SMALLINT     NOT NULL,
    response_body       MEDIUMTEXT   NOT NULL,
    created_at          DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    UNIQUE KEY uk_plot_write_key_seller_key (seller_id, idempotency_key),
    CONSTRAINT chk_plot_write_key_operation CHECK (operation IN ('REGISTER_PLOT', 'UPDATE_PLOT')),
    CONSTRAINT chk_plot_write_key_target CHECK ((operation = 'UPDATE_PLOT') = (registry_entry_id IS NOT NULL)),
    CONSTRAINT chk_plot_write_key_status CHECK (response_status BETWEEN 200 AND 299)
);

CREATE TABLE plot_review
(
    review_id         CHAR(36)     NOT NULL,
    registry_entry_id VARCHAR(255) NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    -- the shape the review was opened on (D113); it cannot change while the review is open, since edits are refused
    -- then. A POINT also keeps its declared area (its D109 circle); NULL for a POLYGON, whose hash is enough.
    geometry_hash     CHAR(64)     NOT NULL,
    area_hectares     DECIMAL(10, 4) NULL,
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
