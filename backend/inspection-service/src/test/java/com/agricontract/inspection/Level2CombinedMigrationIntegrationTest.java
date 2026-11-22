package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** PR #563 at 86878d238433196d8c84f05f33b0d28dfc894930, followed by proposed #266 V9/V10. */
@Testcontainers
class Level2CombinedMigrationIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @Container static final MySQLContainer<?> FRESH = new MySQLContainer<>("mysql:8.0.42");
    @TempDir Path migrations;

    @Test void proposedSequenceMigratesFreshAndUpgradesPreservingReport() throws Exception {
        Path current = Path.of("src/main/resources/db/migration");
        try (var files = Files.list(current)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (name.startsWith("V6__")) name = name.replaceFirst("V6__", "V9__");
                else if (name.startsWith("V7__")) name = name.replaceFirst("V7__", "V10__");
                Files.copy(file, migrations.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        for (String name : new String[]{"V6__create_inspector_signature.sql", "V7__level15_report_file_binding.sql", "V8__report_submission_idempotency.sql"}) {
            try (var source = getClass().getResourceAsStream("/pr563-migrations/" + name)) {
                Files.copy(source, migrations.resolve(name));
            }
        }
        String location = "filesystem:" + migrations.toAbsolutePath().toString().replace('\\', '/');
        var fresh = Flyway.configure().dataSource(FRESH.getJdbcUrl(), FRESH.getUsername(), FRESH.getPassword())
                .locations(location).load();
        assertThat(fresh.migrate().migrationsExecuted).isEqualTo(10);
        fresh.validate();
        var flyway = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations(location).load();
        assertThat(Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations(location).target("5").load().migrate().migrationsExecuted).isEqualTo(5);
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        String report = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO inspection_report (report_id,tier,status,content,report_file_hash) VALUES (?,'LEVEL_2','PENDING_REVIEW','{}',?)", report, "a".repeat(64));
        assertThat(Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations(location).target("8").load().migrate().migrationsExecuted).isEqualTo(3);
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(2);
        flyway.validate();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_report WHERE report_id=?", Integer.class, report)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() AND constraint_name='fk_report_l2_commission'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() AND constraint_name='fk_report_l15_file'", Integer.class)).isEqualTo(1);
    }
}
