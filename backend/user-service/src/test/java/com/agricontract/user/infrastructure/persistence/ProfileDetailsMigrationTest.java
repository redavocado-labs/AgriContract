package com.agricontract.user.infrastructure.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** V18 on a database that already has profiles, a resubmission, decisions and an organization. */
@Testcontainers(disabledWithoutDocker = true)
class ProfileDetailsMigrationTest {

    @Container
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Test
    void v18_backfillsTheQueueTime_theLastDecision_andTheAddress() {
        DriverManagerDataSource source = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(),
                mysql.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target("17").load().migrate();
        profile(jdbc, "verified", "SELLER", "VERIFIED", null, " Quan 7 ");
        profile(jdbc, "rejected", "SELLER", "REJECTED", "Anh mo", null);
        profile(jdbc, "resubmitted", "BUYER", "PENDING", null, null);
        profile(jdbc, "staff", "OPERATOR", "VERIFIED", null, null);
        jdbc.update("INSERT INTO user_profiles (user_id, organization_name, role, email, verification_status,"
                + " created_at) VALUES ('new', 'n', 'SELLER', 'new@x', 'PENDING', '2026-11-01 00:00:00')");
        jdbc.update("INSERT INTO kyc_resubmission VALUES ('resubmitted', 'k', '2026-11-05 00:00:00')");
        jdbc.update("INSERT INTO organization (organization_id, tax_code, type, trading_role, legal_name, status,"
                + " created_at) VALUES ('o', '0312345678', 'ENTERPRISE', 'SELLER', 'Cty', 'VERIFIED', NOW(6))");
        application(jdbc, "first", "verified", "2026-11-02 00:00:00");
        application(jdbc, "second", "rejected", "2026-11-03 00:00:00");

        Flyway.configure().dataSource(source).load().migrate();

        assertThat(jdbc.queryForList("SELECT user_id FROM user_profiles WHERE kyc_submitted_at <> created_at",
                String.class)).containsExactly("resubmitted");
        assertThat(jdbc.queryForObject("SELECT DATE_FORMAT(kyc_submitted_at, '%Y-%m-%d') FROM user_profiles"
                + " WHERE user_id = 'resubmitted'", String.class)).isEqualTo("2026-11-05");
        List<Map<String, Object>> decisions = jdbc.queryForList(
                "SELECT user_id, decision, reason FROM kyc_decision ORDER BY user_id");
        assertThat(decisions).extracting(d -> d.get("user_id") + " " + d.get("decision") + " " + d.get("reason"))
                .containsExactly("rejected REJECTED Anh mo", "resubmitted REJECTED null", "verified VERIFIED null");
        assertThat(jdbc.queryForObject("SELECT address FROM organization", String.class)).isEqualTo("Quan 7");
    }

    private static void profile(JdbcTemplate jdbc, String id, String role, String status, String reason,
                                String address) {
        jdbc.update("INSERT INTO user_profiles (user_id, organization_name, role, email, verification_status,"
                + " rejection_reason, address, verified_by_actor_id, verified_at, created_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, 'op', '2026-11-02 00:00:00', '2026-11-01 00:00:00')",
                id, id, role, id + "@x", status, reason, address);
    }

    private static void application(JdbcTemplate jdbc, String id, String applicant, String decidedAt) {
        jdbc.update("INSERT INTO organization_application (application_id, applicant_user_id, tax_code,"
                + " organization_type, trading_role, applicant_capacity, requested_permissions, bank_code,"
                + " bank_account_number, confirmed_tax_lookup, confirmed_bank_account, status, requested_documents,"
                + " submitted_at, decided_at) VALUES (?, ?, '0312345678', 'ENTERPRISE', 'SELLER',"
                + " 'LEGAL_REPRESENTATIVE', 'TRADE', 'VCB', '0011234567', TRUE, TRUE, 'APPROVED', '[]', ?, ?)",
                id, applicant, decidedAt, decidedAt);
    }
}
