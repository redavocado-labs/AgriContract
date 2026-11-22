package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import com.agricontract.inspection.infrastructure.messaging.Level2CommissionOutbox;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import com.agricontract.inspection.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Tests the database identity boundary; no request idempotency contract is implied. */
@Testcontainers
class Level2ConcurrencyIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @Test void concurrentCallsWithNoEscalationIdentityCannotBeDeduplicated() throws Exception {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        var jdbc = new JdbcTemplate(ds);
        var transactions = new SpringTransactionRunner(new DataSourceTransactionManager(ds), ds);
        String actor = UUID.randomUUID().toString(), contract = UUID.randomUUID().toString();
        String buyer = UUID.randomUUID().toString(), seller = UUID.randomUUID().toString();
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        var usecase = new InitiateLevel2Inspection(() -> new Actor(actor, true), id -> {
            ready.countDown();
            try {
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting to start");
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt(); throw new IllegalStateException(failure);
            }
            return new ContractSnapshot(true, "Example", buyer, seller);
        }, id -> "party@example.org", new OrganizationDirectory() {
            public boolean isMajor(String org) { return true; }
            public String contact(String org) { return "org@example.org"; }
            public void rememberBoa(String org, Verification verification) { throw new AssertionError("Unexpected BoA decision"); }
        }, new JdbcLevel2Commissions(jdbc), new Level2CommissionOutbox(new OutboxWriter(jdbc, new EventEnvelopeCodec())),
                transactions, Clock.systemUTC(), "intake@example.org");
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> usecase.execute(contract, VerificationType.HARDCODED_MAJOR, null));
            var second = executor.submit(() -> usecase.execute(contract, VerificationType.HARDCODED_MAJOR, null));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue(); start.countDown();
            assertThat(first.get(30, TimeUnit.SECONDS).id()).isNotEqualTo(second.get(30, TimeUnit.SECONDS).id());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE contract_id=?", Integer.class, contract)).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.contractId'))=?", Integer.class, contract)).isEqualTo(4);
        } finally { start.countDown(); executor.shutdownNow(); }
    }

    @Test void sameCommissionIdHasOneAtomicWinnerButNewCommissionForContractIsAllowed() throws Exception {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        var jdbc = new JdbcTemplate(ds);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var repo = new JdbcLevel2Commissions(jdbc);
        var outbox = new Level2CommissionOutbox(new OutboxWriter(jdbc, new EventEnvelopeCodec()));
        String contract = UUID.randomUUID().toString();
        var commission = new Commission(UUID.randomUUID().toString(), contract, "Example", Instant.parse("2026-01-01T00:00:00Z"),
                new Verification(VerificationType.HARDCODED_MAJOR, null, null, null));
        var recipients = List.of(new Recipient(UUID.randomUUID().toString(), "buyer@example.org", "BUYER"),
                new Recipient(UUID.randomUUID().toString(), "seller@example.org", "SELLER"),
                new Recipient(null, "org@example.org", "INSPECTOR"));
        var start = new CountDownLatch(1);
        var ready = new CountDownLatch(2);
        var executor = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> attempt = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting to start");
                try {
                    tx.executeWithoutResult(status -> {
                        repo.insert(commission);
                        outbox.append(commission, recipients, "intake@example.org", UUID.randomUUID().toString());
                    });
                    return true;
                } catch (DuplicateKeyException expected) { return false; }
            };
            var first = executor.submit(attempt); var second = executor.submit(attempt);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE commission_id=?", Integer.class, commission.id())).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE aggregate_id=?", Integer.class, commission.id())).isEqualTo(2);
            var later = new Commission(UUID.randomUUID().toString(), contract, "Example", commission.requestedAt(), commission.verification());
            tx.executeWithoutResult(status -> {
                repo.insert(later);
                outbox.append(later, recipients, "intake@example.org", UUID.randomUUID().toString());
            });
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE contract_id=?", Integer.class, contract)).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.contractId'))=?", Integer.class, contract)).isEqualTo(4);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }
}
