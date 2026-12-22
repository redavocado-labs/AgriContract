-- #993: ShedLock's lock table, so the unverified-account purge (D59) runs on one replica at a time.
-- Layout from the ShedLock JDBC provider for MySQL; lock_until/locked_at in UTC with millisecond precision.
-- V13 and V14 are taken by #965 (staff accounts), still open.
CREATE TABLE shedlock (
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMP(3) NOT NULL,
    locked_at  TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    locked_by  VARCHAR(255) NOT NULL,
    PRIMARY KEY (name)
);
