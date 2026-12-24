-- When the parked event happened: the envelope's occurredAt (#1090). contract.created applies the rows of its
-- contract in this order, id as the tie-break, instead of the id order V3 describes: each routing key has its
-- own queue, so events may be parked the wrong way round. NULL for rows parked before this column: they sort
-- by parked_at.
ALTER TABLE parked_contract_event
    ADD COLUMN occurred_at DATETIME(6) NULL AFTER system_event;
