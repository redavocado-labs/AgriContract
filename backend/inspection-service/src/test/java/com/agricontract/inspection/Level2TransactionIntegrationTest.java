package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import com.agricontract.inspection.infrastructure.messaging.*;
import com.agricontract.inspection.infrastructure.persistence.*;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers
class Level2TransactionIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    JdbcTemplate jdbc; SpringTransactionRunner tx; OutboxWriter writer;
    @BeforeEach void setup() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword());
        jdbc = new JdbcTemplate(ds); tx = new SpringTransactionRunner(new DataSourceTransactionManager(ds), ds);
        jdbc.update("DELETE FROM level2_inspection_commission"); jdbc.update("DELETE FROM processed_event"); jdbc.update("DELETE FROM event_outbox");
        jdbc.update("DELETE FROM level2_inspector_allowlist");
        jdbc.update("INSERT INTO level2_inspector_allowlist (organisation_id,name,request_email,certificate_number,lookup_source,added_at) VALUES (?,'Signed Org','org@example.org','cert','ILAC',NOW(6))",Level2Fixtures.uuid());
        writer = spy(new OutboxWriter(jdbc,new EventEnvelopeCodec()));
    }
    private Level2RequestedHandler handler() {
        var service = new InitiateLevel2Inspection(id -> "party@example.org", new JdbcLevel2OrganizationDirectory(jdbc),
                new JdbcLevel2Commissions(jdbc),new Level2CommissionOutbox(writer),
                start -> new VietnamBusinessDays(Set.of()).deadline(start,10),"intake@example.org",tx);
        return new Level2RequestedHandler(service,new ProcessedEventStore(jdbc),tx);
    }
    @Test void applicationRefusesToWriteOutsideTheInboxTransaction() {
        var service = new InitiateLevel2Inspection(id -> "party@example.org", new JdbcLevel2OrganizationDirectory(jdbc),
                new JdbcLevel2Commissions(jdbc), new Level2CommissionOutbox(writer), start -> start, "intake@example.org", tx);
        assertThatThrownBy(() -> service.requested(Level2Fixtures.request()))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertEmpty();
    }
    @Test void dedupAndOpenMilestoneAreNoOpsAndPreserveIdentities() {
        var r = Level2Fixtures.request(); var event = Level2Fixtures.event(r); var handler = handler();
        handler.accept(event); handler.accept(event);
        handler.accept(new com.agricontract.eventing.EventEnvelope(java.util.UUID.randomUUID(),event.eventType(),1,event.occurredAt(),event.producer(),event.aggregateId(),event.correlationId(),null,null,event.payload()));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForMap("SELECT breach_case_id,buyer_id,seller_id,initiated_by_actor_id FROM level2_inspection_commission"))
                .containsEntry("breach_case_id",r.breachCaseId()).containsEntry("buyer_id",r.buyerId())
                .containsEntry("seller_id",r.sellerId()).containsEntry("initiated_by_actor_id",r.initiatedByActorId());
    }
    @Test void failureOfEitherOutboxWriteRollsBackCommissionAndInboxThenRetrySucceeds() {
        var event = Level2Fixtures.event(Level2Fixtures.request());
        doThrow(new IllegalStateException("audit failure")).when(writer).append(any());
        assertThatThrownBy(() -> handler().accept(event)).isInstanceOf(IllegalStateException.class); assertEmpty();
        reset(writer);
        doCallRealMethod().doThrow(new IllegalStateException("notification failure")).when(writer).append(any());
        assertThatThrownBy(() -> handler().accept(event)).isInstanceOf(IllegalStateException.class); assertEmpty();
        reset(writer); handler().accept(event);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(2);
    }
    @Test void inactiveSignedOrganisationStillCommissions() {
        jdbc.update("UPDATE level2_inspector_allowlist SET active=FALSE");
        var event = Level2Fixtures.event(Level2Fixtures.request());
        handler().accept(event); handler().accept(event);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event",Integer.class)).isEqualTo(1);
    }
    @Test void unknownOrganisationIsDataInconsistencyAndRollsBackWithoutEffects() {
        jdbc.update("DELETE FROM level2_inspector_allowlist");
        assertThatThrownBy(() -> handler().accept(Level2Fixtures.event(Level2Fixtures.request())))
                .isInstanceOf(com.agricontract.inspection.application.exception.UnknownLevel2OrganisationException.class)
                .isNotInstanceOf(com.agricontract.inspection.application.exception.InvalidEventPayloadException.class);
        assertEmpty();
    }
    @Test void transientDatabaseFailureRemainsRetryableAndRollsBackInbox() {
        var directory = org.mockito.Mockito.mock(InitiateLevel2Inspection.OrganizationDirectory.class);
        when(directory.commissionContact(any())).thenThrow(new org.springframework.dao.TransientDataAccessResourceException("temporary"));
        var service = new InitiateLevel2Inspection(id -> "party@example.org",directory,new JdbcLevel2Commissions(jdbc),
                new Level2CommissionOutbox(writer),start -> start,"intake@example.org",tx);
        var handler = new Level2RequestedHandler(service,new ProcessedEventStore(jdbc),tx);
        assertThatThrownBy(() -> handler.accept(Level2Fixtures.event(Level2Fixtures.request())))
                .isInstanceOf(org.springframework.dao.TransientDataAccessResourceException.class)
                .isNotInstanceOf(com.agricontract.inspection.application.exception.InvalidEventPayloadException.class);
        assertEmpty();
    }
    private void assertEmpty() {
        for (String table : java.util.List.of("level2_inspection_commission","event_outbox","processed_event"))
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table,Integer.class)).as(table).isZero();
    }
}
