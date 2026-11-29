package com.agricontract.product.testsupport;

import com.agricontract.product.application.port.TransactionRunner;

import java.util.function.Supplier;

/** Unit tests: runs the work directly, without a transaction. */
public final class InlineTransactionRunner implements TransactionRunner {

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return work.get();
    }

    @Override
    public void inTransaction(Runnable work) {
        work.run();
    }
}
