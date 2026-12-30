package com.agricontract.product.infrastructure.persistence;

import com.agricontract.product.domain.model.vo.ContractLifecycleEventType;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** V22 keeps every contract event applied before it claimed under the name its consumer uses (#881). */
@Testcontainers(disabledWithoutDocker = true)
class ProcessedEventMigrationTest {

    @Container
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Test
    void eventsAppliedBefore_stayClaimed_andTheContractHistoryStays() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(),
                mysql.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Flyway.configure().dataSource(dataSource).target("21").load().migrate();
        for (ContractLifecycleEventType type : ContractLifecycleEventType.values()) {
            jdbc.update("INSERT INTO processed_contract_events (event_id, event_type, contract_id, processed_at)"
                            + " VALUES (?, ?, 'contract-1', '2026-12-01 03:00:00.123456')",
                    UUID.randomUUID().toString(), type.name());
        }

        Flyway.configure().dataSource(dataSource).target("22").load().migrate();

        for (ContractLifecycleEventType type : ContractLifecycleEventType.values()) {
            String consumer = type == ContractLifecycleEventType.CONTRACT_CREATED
                    ? "product-service.contract-created" : "product-service.contract-lifecycle";
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event p JOIN processed_contract_events e"
                            + " ON e.event_id = p.event_id WHERE p.consumer_name = ? AND p.event_type = ?"
                            + " AND e.event_type = ?",
                    Integer.class, consumer, type.wireName(), type.name())).as(type.name()).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event", Integer.class))
                .isEqualTo(ContractLifecycleEventType.values().length);
    }
}
