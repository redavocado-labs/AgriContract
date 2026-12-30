package com.agricontract.user.infrastructure.persistence;

import com.agricontract.user.application.port.TransactionRunner;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/** The only place in this service that knows about Spring transactions on the use case side. */
@Component
public class SpringTransactionRunner implements TransactionRunner {

    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readCommitted;
    private final EntityManager entityManager;

    public SpringTransactionRunner(TransactionTemplate transactionTemplate, EntityManager entityManager) {
        this.transactionTemplate = transactionTemplate;
        this.entityManager = entityManager;
        this.readCommitted = new TransactionTemplate(transactionTemplate.getTransactionManager());
        this.readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    @Override
    public void inTransaction(Runnable work) {
        transactionTemplate.executeWithoutResult(status -> work.run());
    }

    @Override
    public <T> T inReadCommittedTransaction(Supplier<T> work) {
        return readCommitted.execute(status -> work.get());
    }

    @Override
    public <T> T inForgottenRead(Supplier<T> work) {
        return transactionTemplate.execute(status -> {
            try {
                return work.get();
            } finally {
                entityManager.clear();
            }
        });
    }
}
