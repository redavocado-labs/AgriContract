package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.OrganizationDirectory;
import org.springframework.jdbc.core.JdbcTemplate;

/** The contact source is not yet defined; no guessed address may be returned. */
public class JdbcLevel2OrganizationDirectory implements OrganizationDirectory {
    private final JdbcTemplate jdbc;
    public JdbcLevel2OrganizationDirectory(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public boolean isMajor(String org) {
        return !jdbc.queryForList("SELECT org FROM level2_inspector_allowlist WHERE org = ? AND verification_type = 'HARDCODED_MAJOR'", String.class, org).isEmpty();
    }
    @Override public String contact(String org) {
        throw new IllegalStateException("No approved organization contact source");
    }
}
