package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers
class Level2IntakeMigrationTest {
    @Container static final MySQLContainer<?> MYSQL=new MySQLContainer<>("mysql:8.0.42");
    @Test void upgradesV11PreservingChecksumsReportsForeignKeysAndRuntimePermissions() {
        var base=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).target("11").load();base.migrate();
        var jdbc=new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()));
        var history=jdbc.queryForList("SELECT version,checksum FROM flyway_schema_history ORDER BY installed_rank");
        String report=Level2Fixtures.uuid();jdbc.update("INSERT INTO inspection_report(report_id,tier,status,content,report_file_hash) VALUES (?,'LEVEL_2','PENDING_REVIEW','{}',?)",report,"a".repeat(64));
        var upgrade=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).target("12").load();assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(1);upgrade.validate();
        assertThat(jdbc.queryForList("SELECT version,checksum FROM flyway_schema_history WHERE version<>'12' ORDER BY installed_rank")).isEqualTo(history);
        assertThat(jdbc.queryForObject("SELECT status FROM inspection_report WHERE report_id=?",String.class,report)).isEqualTo("PENDING_REVIEW");
        assertThatThrownBy(() -> jdbc.update("UPDATE inspection_report SET commission_id=? WHERE report_id=?",Level2Fixtures.uuid(),report)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() AND constraint_name IN ('fk_report_l15_assignment','fk_report_l2_commission','fk_report_l15_file')",Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT datetime_precision FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='inspection_report' AND column_name='received_at'",Integer.class)).isEqualTo(6);
        jdbc.update("INSERT INTO level2_file_receipt(file_id,event_id) VALUES (?,?)",Level2Fixtures.uuid(),Level2Fixtures.uuid());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_file_receipt",Integer.class)).isEqualTo(1);
        var retention=Flyway.configure().dataSource(MYSQL.getJdbcUrl(),MYSQL.getUsername(),MYSQL.getPassword()).load();
        assertThat(retention.migrate().migrationsExecuted).isEqualTo(1);retention.validate();
        assertThat(jdbc.queryForObject("SELECT datetime_precision FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='level2_manual_report_file' AND column_name='attached_confirmed_at'",Integer.class)).isEqualTo(6);
    }
}
