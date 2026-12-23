-- Lifecycle events (contract.signed, .withdrawn, ...) consumed before the contract.created of their contract
-- (#985): each routing key has its own queue, so their order is not guaranteed. contract.created opens the
-- chat, applies the rows of its contract in id order and deletes them. Rows of a contract that never gets a
-- chat are purged after 30 days (ParkedEventPurgeJob).
CREATE TABLE parked_contract_event (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    contract_id  CHAR(36)    NOT NULL,
    status       VARCHAR(30) NOT NULL,
    system_event VARCHAR(30) NULL,
    parked_at    DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_parked_contract_event_contract (contract_id),
    INDEX idx_parked_contract_event_parked_at (parked_at)
);
