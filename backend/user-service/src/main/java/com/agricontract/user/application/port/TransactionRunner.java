package com.agricontract.user.application.port;

import java.util.function.Supplier;

/**
 * Runs work atomically: everything inside commits together or not at all, and a runtime exception thrown by the
 * work rolls it back and propagates. Work that must happen after commit stays outside the lambda.
 */
public interface TransactionRunner {

    <T> T inTransaction(Supplier<T> work);

    void inTransaction(Runnable work);

    /**
     * As inTransaction, READ COMMITTED: every read sees what committed before it, so a check made after taking a row
     * lock sees what the previous holder of that lock wrote (under REPEATABLE READ a plain read made earlier in the
     * transaction would pin an older snapshot).
     */
    default <T> T inReadCommittedTransaction(Supplier<T> work) {
        return inTransaction(work);
    }

    /**
     * Reads for a check that a later transaction of the same request repeats under a lock. Nothing read here is kept:
     * in a web request both transactions share one persistence session, and the locked read would otherwise answer the
     * entity loaded here instead of the row as it is by then. The work must not write.
     */
    default <T> T inForgottenRead(Supplier<T> work) {
        return inTransaction(work);
    }
}
