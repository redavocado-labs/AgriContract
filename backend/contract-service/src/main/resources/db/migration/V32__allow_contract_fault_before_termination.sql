-- A final contract-level fault can be the basis for a later termination. The no-fault
-- deposit return stays unique. V30 makes the termination itself unique per contract.
ALTER TABLE remedy_decision
    MODIFY COLUMN contract_level_key VARCHAR(255)
        GENERATED ALWAYS AS (CASE WHEN milestone_id IS NULL AND breach_case_id IS NULL
            AND final_breaching_role IS NULL THEN contract_id END) STORED;
