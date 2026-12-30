-- Contract event dedupe moves to the shared ProcessedEventStore (#881). Additive only.
-- Table from backend/shared/java-eventing/src/main/resources/db/eventing/V1__create_eventing_tables.sql; event_outbox is
-- not copied, product-service keeps its own outbox.
CREATE TABLE processed_event (
    consumer_name VARCHAR(100) NOT NULL,
    event_id      CHAR(36)     NOT NULL,
    event_type    VARCHAR(100) NOT NULL,
    processed_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (consumer_name, event_id)
);

-- Events applied before this migration stay claimed, so a late redelivery or DLQ replay is still skipped.
-- processed_contract_events stays: the orphan reaper and contract.signed look events up by contract_id there.
INSERT INTO processed_event (consumer_name, event_id, event_type, processed_at)
SELECT CASE event_type
           WHEN 'CONTRACT_CREATED' THEN 'product-service.contract-created'
           ELSE 'product-service.contract-lifecycle'
       END,
       event_id,
       CASE event_type
           WHEN 'CONTRACT_CREATED' THEN 'contract.created'
           WHEN 'CONTRACT_SIGNED' THEN 'contract.signed'
           WHEN 'CONTRACT_ACTIVATED' THEN 'contract.activated'
           WHEN 'CONTRACT_ACTIVATION_FAILED' THEN 'contract.activation_failed'
           WHEN 'CONTRACT_WITHDRAWN' THEN 'contract.withdrawn'
           ELSE event_type
       END,
       processed_at
FROM processed_contract_events;
