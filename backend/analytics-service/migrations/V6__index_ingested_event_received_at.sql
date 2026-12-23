-- The retention job (#853) looks for rows by age; without this index every run scans the whole table.
CREATE INDEX idx_ingested_event_received ON analytics_ingested_event (received_at);
