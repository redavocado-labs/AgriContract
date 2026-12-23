package com.agricontract.escrow.application.dto;

/** One ledger entry as the caller of the statement sees it (D121). */
public record StatementLine(StatementLedgerEntry entry, Direction direction) {

    /** LOCKED: into escrow. IN: paid to the caller. OUT: the caller's locked money paid to the other party. */
    public enum Direction {
        LOCKED, IN, OUT
    }
}
