package com.agricontract.inspection;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class Level2MigrationIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @Test void upgradePreservesHistoryAndEnforcesCommissionConstraints() {
        var config = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        config.target("9").load().migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        var history = jdbc.queryForList("SELECT version, checksum FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");
        var flyway = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).target("10").load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
        flyway.validate();
        assertThat(jdbc.queryForList("SELECT version, checksum FROM flyway_schema_history WHERE version IN ('1','2','3','4','5','6','7','8','9') ORDER BY installed_rank")).isEqualTo(history);
        String id = UUID.randomUUID().toString();
        String contract = UUID.randomUUID().toString();
        String insert = "INSERT INTO level2_inspection_commission (commission_id,contract_id,org,intake_case_id,status,requested_at,org_verification_type) VALUES (?,?,'Example',?,'REQUESTED',NOW(6),'HARDCODED_MAJOR')";
        jdbc.update(insert, id, contract, null);
        jdbc.update(insert, UUID.randomUUID().toString(), contract, null);
        assertThatThrownBy(() -> jdbc.update(insert, id, contract, null)).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        jdbc.update(insert, UUID.randomUUID().toString(), contract, "case-1");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID().toString(), contract, "case-1")).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO level2_inspection_commission (commission_id,contract_id,org,status,requested_at,org_verification_type) VALUES (?,?,'Example','REQUESTED',NOW(6),'ARBITRATOR_AD_HOC')", UUID.randomUUID().toString(), contract)).hasRootCauseInstanceOf(java.sql.SQLException.class).hasMessageContaining("chk_l2_verification_evidence");
        String report = "INSERT INTO inspection_report (report_id,tier,status,content,report_file_hash,commission_id) VALUES (?,'LEVEL_2','PENDING_REVIEW','{}',?,?)";
        assertThatThrownBy(() -> jdbc.update(report, UUID.randomUUID().toString(), "a".repeat(64), UUID.randomUUID().toString())).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        jdbc.update(report, UUID.randomUUID().toString(), "a".repeat(64), id);
    }
}
