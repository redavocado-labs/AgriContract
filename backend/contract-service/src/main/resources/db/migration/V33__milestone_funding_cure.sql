CREATE TABLE milestone_funding_cure (
    milestone_id VARCHAR(36) NOT NULL PRIMARY KEY,
    deadline TIMESTAMP(6) NOT NULL,
    paused_at TIMESTAMP(6) NULL,
    decided_at TIMESTAMP(6) NULL,
    INDEX idx_funding_cure_due (decided_at, paused_at, deadline),
    CONSTRAINT fk_funding_cure_milestone FOREIGN KEY (milestone_id) REFERENCES milestone(milestone_id)
);
