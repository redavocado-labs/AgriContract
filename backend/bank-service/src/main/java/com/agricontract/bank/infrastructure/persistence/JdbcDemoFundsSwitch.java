package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.application.port.DemoFundsSwitch;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Clock;

/** D122 demo switch on bank_db.demo_insufficient_funds. Only wired when bank.demo-controls.enabled=true. */
@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "bank.demo-controls", name = "enabled", havingValue = "true")
public class JdbcDemoFundsSwitch implements DemoFundsSwitch {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Override
    public boolean isInsufficient(String userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM demo_insufficient_funds WHERE user_id = ? AND insufficient = TRUE)",
                Boolean.class, userId));
    }

    @Override
    public void set(String userId, boolean insufficient) {
        // Upsert: the same value again only moves updated_at.
        jdbc.update("""
                INSERT INTO demo_insufficient_funds (user_id, insufficient, updated_at) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE insufficient = VALUES(insufficient), updated_at = VALUES(updated_at)""",
                userId, insufficient, Timestamp.from(clock.instant()));
    }
}
