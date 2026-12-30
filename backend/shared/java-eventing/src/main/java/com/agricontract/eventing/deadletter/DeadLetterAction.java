package com.agricontract.eventing.deadletter;

/** What happened to a dead letter, as written to dead_letter_action, and the status it leads to. */
enum DeadLetterAction {
    PROPOSED(DeadLetterStatus.PROPOSED),
    /** An ADMIN approved the proposal and the message was sent. */
    APPROVED(DeadLetterStatus.REPLAYED),
    REFUSED(DeadLetterStatus.OPEN),
    /** Sent by an OPERATOR; its queue needs no approval. */
    REPLAYED(DeadLetterStatus.REPLAYED),
    PARKED(DeadLetterStatus.PARKED),
    /** The proposer's account was locked. */
    CANCELLED(DeadLetterStatus.OPEN),
    FAILED_AGAIN(null); // the store decides: only a REPLAYED row reopens

    private final DeadLetterStatus next;

    DeadLetterAction(DeadLetterStatus next) {
        this.next = next;
    }

    DeadLetterStatus next() {
        return next;
    }
}
