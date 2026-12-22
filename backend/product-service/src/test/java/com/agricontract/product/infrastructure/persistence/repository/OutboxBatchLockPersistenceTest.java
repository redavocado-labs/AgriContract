package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.PENDING;
import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.PUBLISHED;
import static org.assertj.core.api.Assertions.assertThat;

/** #987: OutboxPoller's batch read takes PENDING rows in insertion order, at most the limit, skipping locked rows. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class OutboxBatchLockPersistenceTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired private ProductDomainEventJpaRepository repository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        for (int i = 1; i <= 5; i++) {
            repository.save(row("e" + i, PENDING));
        }
        repository.save(row("done", PUBLISHED));
    }

    @Test
    void batch_isPendingOnly_inInsertionOrder_upToTheLimit() {
        List<String> batch = new TransactionTemplate(transactionManager).execute(status ->
                eventIds(repository.lockPendingBatch(3)));

        assertThat(batch).containsExactly("e1", "e2", "e3");
    }

    @Test
    void aSecondPoller_skipsTheRowsTheFirstHolds() throws Exception {
        CountDownLatch firstHoldsItsBatch = new CountDownLatch(1);
        CountDownLatch secondDone = new CountDownLatch(1);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        CompletableFuture<List<String>> first = CompletableFuture.supplyAsync(() -> tx.execute(status -> {
            List<String> ids = eventIds(repository.lockPendingBatch(3));
            firstHoldsItsBatch.countDown();
            await(secondDone);
            return ids;
        }));
        assertThat(firstHoldsItsBatch.await(10, TimeUnit.SECONDS)).isTrue();
        List<String> second = tx.execute(status -> eventIds(repository.lockPendingBatch(3)));
        secondDone.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).containsExactly("e1", "e2", "e3");
        assertThat(second).containsExactly("e4", "e5");
    }

    private static List<String> eventIds(List<ProductDomainEventJpaEntity> rows) {
        return rows.stream().map(ProductDomainEventJpaEntity::getEventId).toList();
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ProductDomainEventJpaEntity row(String eventId, ProductDomainEventJpaEntity.Status status) {
        return ProductDomainEventJpaEntity.builder()
                .eventId(eventId).eventType("category.approved").aggregateId("category-" + eventId)
                .payload("{}").status(status).build();
    }
}
