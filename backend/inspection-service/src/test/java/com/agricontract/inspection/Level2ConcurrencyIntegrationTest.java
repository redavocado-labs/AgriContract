package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.eventing.*;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import com.agricontract.inspection.infrastructure.messaging.*;
import com.agricontract.inspection.infrastructure.persistence.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers
class Level2ConcurrencyIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @ParameterizedTest @ValueSource(booleans={true,false})
    void concurrentSameEventOrDistinctCommandsCreateOneCommissionAndOnePairOfEvents(boolean sameEvent) throws Exception {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
        var jdbc = new JdbcTemplate(ds); var tx = new SpringTransactionRunner(new DataSourceTransactionManager(ds),ds);
        var service = new InitiateLevel2Inspection(id -> "party@example.org", org -> "org@example.org", new JdbcLevel2Commissions(jdbc),
                new Level2CommissionOutbox(new OutboxWriter(jdbc,new EventEnvelopeCodec())),
                start -> new VietnamBusinessDays(Set.of()).deadline(start,10),"intake@example.org",tx);
        var handler = new Level2RequestedHandler(service,new ProcessedEventStore(jdbc),tx);
        var event = Level2Fixtures.event(Level2Fixtures.request());
        var other = sameEvent ? event : new EventEnvelope(UUID.randomUUID(),event.eventType(),1,event.occurredAt(),event.producer(),event.aggregateId(),event.correlationId(),null,null,event.payload());
        var start = new CountDownLatch(1); var ready = new CountDownLatch(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> { ready.countDown(); await(start); handler.accept(event); });
            var second = executor.submit(() -> { ready.countDown(); await(start); handler.accept(other); });
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); start.countDown();
            first.get(30,TimeUnit.SECONDS); second.get(30,TimeUnit.SECONDS);
        } finally { start.countDown(); }
        var contract = event.payload().get("contractId");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE contract_id=?",Integer.class,contract)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox WHERE JSON_UNQUOTE(JSON_EXTRACT(envelope,'$.payload.contractId'))=?",Integer.class,contract)).isEqualTo(2);
    }
    private static void await(CountDownLatch latch) { try { if (!latch.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("timeout"); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new IllegalStateException(ex); } }
}
