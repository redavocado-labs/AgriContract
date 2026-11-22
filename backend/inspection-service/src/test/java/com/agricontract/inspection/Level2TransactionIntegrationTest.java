package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import com.agricontract.inspection.infrastructure.messaging.Level2CommissionOutbox;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2OrganizationDirectory;
import com.agricontract.inspection.infrastructure.persistence.SpringTransactionRunner;
import java.time.Clock;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class Level2TransactionIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @Test void writesBothEventsAndRollsBackOnEitherOutboxFailure() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        var jdbc = new JdbcTemplate(ds);
        var directory = new JdbcLevel2OrganizationDirectory(jdbc);
        assertThat(directory.isMajor("Signed Org")).isFalse();
        jdbc.update("INSERT INTO level2_inspector_allowlist (org, verification_type) VALUES ('Signed Org','HARDCODED_MAJOR')");
        assertThat(directory.isMajor("Signed Org")).isTrue();
        assertThatThrownBy(() -> directory.contact("Signed Org")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO level2_inspector_allowlist (org, verification_type, verification_reference, verified_by_arbitrator_id, verified_at) VALUES ('Ad Hoc','ARBITRATOR_AD_HOC','ref',?,NOW(6))", UUID.randomUUID().toString()))
                .hasMessageContaining("chk_l2_allowlist_type");
        var tx = new SpringTransactionRunner(new DataSourceTransactionManager(ds), ds);
        var writer = spy(new OutboxWriter(jdbc, new EventEnvelopeCodec()));
        var repo = new JdbcLevel2Commissions(jdbc);
        var publisher = new Level2CommissionOutbox(writer);
        String actor = UUID.randomUUID().toString(), contract = UUID.randomUUID().toString();
        String buyer = UUID.randomUUID().toString(), seller = UUID.randomUUID().toString();
        var usecase = new InitiateLevel2Inspection(() -> new Actor(actor, true),
                id -> new ContractSnapshot(true, "Signed Org", buyer, seller), id -> "party@example.org",
                new OrganizationDirectory() {
                    public boolean isMajor(String org) { return true; }
                    public String contact(String org) { return "org@example.org"; }
                    public void rememberBoa(String org, Verification verification) { directory.rememberBoa(org, verification); }
                }, repo, publisher, tx, Clock.systemUTC(), "intake@example.org");
        var commission = usecase.execute(contract, VerificationType.HARDCODED_MAJOR, null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission", Integer.class)).isEqualTo(1);
        var rows = jdbc.queryForList("SELECT event_type,envelope FROM event_outbox ORDER BY id");
        assertThat(rows).hasSize(2);
        assertThat(rows.toString()).contains("inspection.level2_commissioned", "notification.level2_commission_requested", commission.id());
        var failingInsert = new InitiateLevel2Inspection(() -> new Actor(actor, true),
                id -> new ContractSnapshot(true, "Signed Org", buyer, seller), id -> "party@example.org",
                new OrganizationDirectory() {
                    public boolean isMajor(String org) { return true; }
                    public String contact(String org) { return "org@example.org"; }
                    public void rememberBoa(String org, Verification verification) { directory.rememberBoa(org, verification); }
                }, c -> { repo.insert(c); throw new IllegalStateException("insert failure"); },
                publisher, tx, Clock.systemUTC(), "intake@example.org");
        assertThatThrownBy(() -> failingInsert.execute(contract, VerificationType.HARDCODED_MAJOR, null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("insert failure");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(2);
        clearInvocations(writer);
        doThrow(new IllegalStateException("audit failure")).when(writer).append(any());
        assertThatThrownBy(() -> usecase.execute(contract, VerificationType.HARDCODED_MAJOR, null)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(2);
        reset(writer);
        doCallRealMethod().doThrow(new IllegalStateException("notification failure")).when(writer).append(any());
        assertThatThrownBy(() -> usecase.execute(contract, VerificationType.HARDCODED_MAJOR, null)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(2);
        reset(writer);
        doCallRealMethod().when(writer).append(any());
        var boa = new InitiateLevel2Inspection(() -> new Actor(actor, true),
                id -> new ContractSnapshot(true, "BoA Org", buyer, seller), id -> "party@example.org",
                new OrganizationDirectory() {
                    public boolean isMajor(String org) { return directory.isMajor(org); }
                    public String contact(String org) { return "org@example.org"; }
                    public void rememberBoa(String org, Verification verification) { directory.rememberBoa(org, verification); }
                }, repo, publisher, tx, Clock.systemUTC(), "intake@example.org");
        boa.execute(contract, VerificationType.BOA_VERIFIED, "certificate-1");
        assertThat(jdbc.queryForMap("SELECT verification_type, verification_reference, verified_by_arbitrator_id FROM level2_inspector_allowlist WHERE org='BoA Org'"))
                .containsEntry("verification_type", "BOA_VERIFIED").containsEntry("verification_reference", "certificate-1")
                .containsEntry("verified_by_arbitrator_id", actor);
        var adHoc = new InitiateLevel2Inspection(() -> new Actor(actor, true),
                id -> new ContractSnapshot(true, "Ad Hoc Org", buyer, seller), id -> "party@example.org",
                new OrganizationDirectory() {
                    public boolean isMajor(String org) { return directory.isMajor(org); }
                    public String contact(String org) { return "org@example.org"; }
                    public void rememberBoa(String org, Verification verification) { directory.rememberBoa(org, verification); }
                }, repo, publisher, tx, Clock.systemUTC(), "intake@example.org");
        adHoc.execute(contract, VerificationType.ARBITRATOR_AD_HOC, "case-only");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspector_allowlist WHERE org='Ad Hoc Org'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT verification_reference FROM level2_inspector_allowlist WHERE org='BoA Org'", String.class))
                .isEqualTo("certificate-1");
    }
}
