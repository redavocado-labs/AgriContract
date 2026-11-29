-- D122, bank design §3.6: demo-only switch. A user with insufficient = TRUE gets every lock command answered
-- bank.lock_failed INSUFFICIENT_BALANCE. The mock keeps no account balance; this table is the stand-in. It is read
-- only when bank.demo-controls.enabled=true and stays empty everywhere else. Not money data: the ledger is untouched.
CREATE TABLE demo_insufficient_funds (
    user_id      CHAR(36)    NOT NULL PRIMARY KEY,
    insufficient BOOLEAN     NOT NULL,
    updated_at   DATETIME(6) NOT NULL
);
