package com.agricontract.reputation.infrastructure;

import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.PairRiskStore.Detection;
import com.agricontract.reputation.application.port.PairRiskStore.PairId;
import com.agricontract.reputation.application.port.TransactionRunner;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import com.agricontract.reputation.infrastructure.contract.FrozenSchemas;
import com.agricontract.reputation.infrastructure.messaging.ExpirePairRiskJob;
import com.agricontract.reputation.infrastructure.messaging.OutboxPairRiskExpiryPublisher;
import com.agricontract.reputation.infrastructure.persistence.JdbcPairRiskStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "gateway.internal-secret=test-only-gateway-secret"
})
class PairRiskMySqlTest {
    private static final Instant INITIAL = Instant.parse("2024-08-31T10:15:30.123456Z");
    private static final Instant DEADLINE = Instant.parse("2025-02-28T10:15:30.123456Z");
    private static final String CORRELATION = "pair-expiry-test";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ReputationDatabaseFixture.properties(registry);
    }

    @Autowired PairRiskStore pairs;
    @Autowired ManagePairRisk risk;
    @Autowired TransactionRunner transactions;
    @Autowired OutboxPairRiskExpiryPublisher publisher;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    private final PairId pair = new PairId(UUID.randomUUID(), UUID.randomUUID());

    @BeforeEach void clean() {
        var admin = ReputationDatabaseFixture.ADMIN;
        admin.update("DELETE FROM pair_risk_detection_receipt");
        admin.update("DELETE FROM pair_risk_state");
        admin.update("DELETE FROM event_outbox WHERE event_type = 'reputation.elevated_risk_cleared'");
    }

    @Test void firstDetectionAndRecurrenceUseTheLatestPatternAndPreserveFirstDetection() {
        var initial = detection(INITIAL, 5);
        risk.detect(initial);
        assertThat(pairs.listElevated(0, 20).content()).containsExactly(
                new PairRiskStore.ElevatedPair(pair, INITIAL, INITIAL, DEADLINE, 5));

        risk.detect(new Detection(initial.eventId(), pair, INITIAL.plusSeconds(100), 90));
        var latest = INITIAL.plusSeconds(10);
        risk.detect(detection(latest, 6));
        risk.detect(detection(INITIAL.plusSeconds(5), 7));

        assertThat(pairs.listElevated(0, 20).content()).containsExactly(
                new PairRiskStore.ElevatedPair(pair, INITIAL, latest, DEADLINE.plusSeconds(10), 6));
        assertThat(receipts()).isEqualTo(3);
    }

    @Test void deadlineIsInclusiveAndRecurrenceDefersIt() throws Exception {
        risk.detect(detection(INITIAL, 5));
        runExpiry(DEADLINE.minusNanos(1000));
        assertThat(status()).isEqualTo("ELEVATED_RISK");
        risk.detect(detection(INITIAL.plusSeconds(1), 6));
        runExpiry(DEADLINE);
        assertThat(status()).isEqualTo("ELEVATED_RISK");
        assertThat(clearanceCount()).isZero();

        var due = DEADLINE.plusSeconds(1);
        runExpiry(due);
        runExpiry(due);
        assertThat(status()).isEqualTo("NORMAL");
        assertThat(clearanceCount()).isEqualTo(1);
        var event = json.readTree(jdbc.queryForObject(
                "SELECT envelope FROM event_outbox WHERE event_type = 'reputation.elevated_risk_cleared'", String.class));
        FrozenSchemas.assertEvent("reputationElevatedRiskCleared", event);
        assertThat(event.path("occurredAt").asText()).isEqualTo(due.toString());
        assertThat(event.path("correlationId").asText()).isNotEmpty();
        var payload = event.path("payload");
        assertThat(payload.path("buyerId").asText()).isEqualTo(pair.buyerId().toString());
        assertThat(payload.path("sellerId").asText()).isEqualTo(pair.sellerId().toString());
        assertThat(payload.path("clearReason").asText()).isEqualTo("EXPIRED_NO_RECURRENCE");
        assertThat(payload.path("reason").asText()).isNotBlank();
        for (var field : new String[]{"clearedByArbitratorId", "proposedByOperatorId", "approvedByArbitratorId"}) {
            assertThat(payload.path(field).isNull()).as(field).isTrue();
        }
    }

    @Test void persistedReceiptPreventsReopeningButARealNewDetectionStartsAnotherEpisode() {
        var initial = detection(INITIAL, 5);
        risk.detect(initial);
        risk.expire(pair, DEADLINE, CORRELATION);
        var restarted = new ManagePairRisk(new JdbcPairRiskStore(jdbc), publisher, transactions, 6);
        restarted.detect(initial);
        assertThat(status()).isEqualTo("NORMAL");

        var next = DEADLINE.plusSeconds(1);
        restarted.detect(detection(next, 7));
        assertThat(pairs.listElevated(0, 20).content().getFirst().firstDetectedAt()).isEqualTo(next);
        assertThat(status()).isEqualTo("ELEVATED_RISK");
        assertThat(receipts()).isEqualTo(2);
    }

    @Test void anOlderUnseenDetectionReopensWithoutRegressingLatestDetectionOrDeadline() {
        risk.detect(detection(INITIAL, 5));
        risk.expire(pair, DEADLINE, CORRELATION);
        risk.detect(detection(INITIAL.minusSeconds(60), 2));

        assertThat(pairs.listElevated(0, 20).content()).containsExactly(
                new PairRiskStore.ElevatedPair(pair, INITIAL.minusSeconds(60), INITIAL, DEADLINE, 5));
    }

    @Test void publishingFailureRollsBackBothClearanceAndOutboxInsert() {
        risk.detect(detection(INITIAL, 5));
        var failing = new ManagePairRisk(pairs, (id, time, correlation) -> {
            publisher.publish(id, time, correlation);
            throw new IllegalStateException("simulated outbox failure");
        }, transactions, 6);
        assertThatThrownBy(() -> failing.expire(pair, DEADLINE, CORRELATION)).isInstanceOf(IllegalStateException.class);
        assertThat(status()).isEqualTo("ELEVATED_RISK");
        assertThat(clearanceCount()).isZero();
        risk.expire(pair, DEADLINE, CORRELATION);
        assertThat(status()).isEqualTo("NORMAL");
        assertThat(clearanceCount()).isEqualTo(1);
    }

    @Test void concurrentDetectionAndExpiryWorkersProduceOnePairAndOneClearance() throws Exception {
        var recent = INITIAL.plusSeconds(10);
        concurrently(() -> risk.detect(detection(INITIAL, 5)), () -> risk.detect(detection(recent, 6)));
        assertThat(pairs.listElevated(0, 20).content()).singleElement().satisfies(row -> {
            assertThat(row.lastDetectedAt()).isEqualTo(recent);
            assertThat(row.contractCount()).isEqualTo(6);
        });
        assertThat(receipts()).isEqualTo(2);

        var due = DEADLINE.plusSeconds(10);
        concurrently(() -> risk.expire(pair, due, CORRELATION), () -> risk.expire(pair, due, CORRELATION));
        assertThat(status()).isEqualTo("NORMAL");
        assertThat(clearanceCount()).isEqualTo(1);
    }

    @Test void staffProjectionPaginatesNewestFirstAndGovernanceOwnsManualEvent() {
        risk.detect(detection(INITIAL, 5));
        var other = new PairId(pair.sellerId(), pair.buyerId());
        risk.detect(new Detection(UUID.randomUUID(), other, INITIAL.plusSeconds(1), 6));
        assertThat(pairs.listElevated(0, 1).content().getFirst().pair()).isEqualTo(other);
        assertThat(pairs.listElevated(1, 1).content().getFirst().pair()).isEqualTo(pair);
        assertThat(pairs.listElevated(2, 1)).isEqualTo(new PairRiskStore.Page(List.of(), 2));

        assertThat(transactions.inTransaction(() -> pairs.findElevatedForUpdate(pair))).isPresent();
        assertThatThrownBy(() -> transactions.inTransaction(() -> {
            assertThat(pairs.clearByGovernance(pair)).isTrue();
            throw new IllegalStateException("approval failed");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(status()).isEqualTo("ELEVATED_RISK");

        assertThat(transactions.inTransaction(() -> pairs.clearByGovernance(pair))).isTrue();
        assertThat(transactions.inTransaction(() -> pairs.clearByGovernance(pair))).isFalse();
        risk.expire(pair, DEADLINE, CORRELATION);
        assertThat(clearanceCount()).isZero();
    }

    private Detection detection(Instant time, int count) {
        return new Detection(UUID.randomUUID(), pair, time, count);
    }

    private int receipts() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM pair_risk_detection_receipt", Integer.class);
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM pair_risk_state WHERE buyer_id = ? AND seller_id = ?",
                String.class, pair.buyerId().toString(), pair.sellerId().toString());
    }

    private int clearanceCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM event_outbox WHERE event_type = 'reputation.elevated_risk_cleared'", Integer.class);
    }

    private void runExpiry(Instant cutoff) {
        new ExpirePairRiskJob(new com.agricontract.reputation.application.usecase.ExpirePairRisk(pairs, risk, Clock.fixed(cutoff, ZoneOffset.UTC)), 1).run();
    }

    private static void concurrently(Runnable left, Runnable right) throws Exception {
        var ready = new CountDownLatch(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var a = workers.submit(() -> {
                ready.countDown();
                if (!ready.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("worker timeout");
                left.run();
                return null;
            });
            var b = workers.submit(() -> {
                ready.countDown();
                if (!ready.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("worker timeout");
                right.run();
                return null;
            });
            a.get(20, TimeUnit.SECONDS);
            b.get(20, TimeUnit.SECONDS);
        }
    }
}
