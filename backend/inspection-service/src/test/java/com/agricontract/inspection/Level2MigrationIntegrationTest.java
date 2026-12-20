package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commission;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers
class Level2MigrationIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @Test void upgradePreservesHistoryAndEnforcesCommissionConstraints() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).target("9").load().migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        var history = jdbc.queryForList("SELECT version,checksum FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");
        var flyway = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(4); flyway.validate();
        assertThat(jdbc.queryForList("SELECT version,checksum FROM flyway_schema_history WHERE version IN ('1','2','3','4','5','6','7','8','9') ORDER BY installed_rank")).isEqualTo(history);
        var c = Level2Fixtures.commission(); var repo = new JdbcLevel2Commissions(jdbc);
        assertThat(repo.insertIfAbsent(c)).isTrue(); assertThat(repo.insertIfAbsent(c)).isFalse();
        assertThat(repo.insertIfAbsent(new Commission(Level2Fixtures.uuid(), c.request(), c.reportDueAt(), c.requestEmail()))).isFalse();
        assertThat(jdbc.queryForMap("SELECT status,breach_case_id,buyer_id,seller_id,initiated_by_actor_id FROM level2_inspection_commission"))
                .containsEntry("status", "REQUESTED").containsEntry("breach_case_id", c.request().breachCaseId())
                .containsEntry("buyer_id", c.request().buyerId()).containsEntry("seller_id", c.request().sellerId())
                .containsEntry("initiated_by_actor_id", c.request().initiatedByActorId());
        String report = "INSERT INTO inspection_report (report_id,tier,status,content,report_file_hash,commission_id) VALUES (?,'LEVEL_2','PENDING_REVIEW','{}',?,?)";
        assertThatThrownBy(() -> jdbc.update(report, Level2Fixtures.uuid(), "a".repeat(64), Level2Fixtures.uuid())).isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update(report, Level2Fixtures.uuid(), "a".repeat(64), c.id());
        assertThatThrownBy(() -> jdbc.update("DELETE FROM level2_inspection_commission WHERE commission_id=?", c.id())).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='level2_inspection_commission'", String.class))
                .doesNotContain("org_verification_type", "verification_reference", "verified_by_arbitrator_id", "verified_at");
    }
}
