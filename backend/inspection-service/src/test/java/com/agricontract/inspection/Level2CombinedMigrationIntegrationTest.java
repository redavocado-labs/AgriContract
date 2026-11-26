package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Uses the actual merged V1-V9 files and the unpublished V10-V11 files. */
@Testcontainers
class Level2CombinedMigrationIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @Container static final MySQLContainer<?> FRESH = new MySQLContainer<>("mysql:8.0.42");

    @Test void migratesFreshAndUpgradesRealV9WithoutChangingChecksums() {
        var fresh = Flyway.configure().dataSource(FRESH.getJdbcUrl(), FRESH.getUsername(), FRESH.getPassword()).load();
        assertThat(fresh.migrate().migrationsExecuted).isEqualTo(11);
        fresh.validate();

        var flyway = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load();
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("9").load().migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT version,checksum FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");
        String report = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO inspection_report (report_id,tier,status,content,report_file_hash) VALUES (?,'LEVEL_2','PENDING_REVIEW','{}',?)",
                report, "a".repeat(64));

        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(2);
        flyway.validate();
        assertThat(jdbc.queryForList("SELECT version,checksum FROM flyway_schema_history WHERE version IN ('1','2','3','4','5','6','7','8','9') ORDER BY installed_rank"))
                .isEqualTo(history);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE report_id=?", Integer.class, report)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() AND constraint_name='fk_report_l2_commission'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT collation_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='level2_inspection_commission' AND column_name='commission_id'", String.class)).isEqualTo("ascii_bin");
        assertThat(jdbc.queryForObject("SELECT collation_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='inspection_report' AND column_name='commission_id'", String.class)).isEqualTo("ascii_bin");
        String contract = UUID.randomUUID().toString();
        String insert = "INSERT INTO level2_inspection_commission (commission_id,contract_id,org,status,requested_at,org_verification_type) VALUES (?,?,'Example','REQUESTED',NOW(6),'HARDCODED_MAJOR')";
        jdbc.update(insert, UUID.randomUUID().toString(), contract);
        jdbc.update(insert, UUID.randomUUID().toString(), contract);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE contract_id=?", Integer.class, contract)).isEqualTo(2);
        assertThatThrownBy(() -> jdbc.update("UPDATE inspection_report SET commission_id=? WHERE report_id=?",
                UUID.randomUUID().toString(), report)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
