package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.OrganizationDirectory;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcLevel2OrganizationDirectory implements OrganizationDirectory {
    private final JdbcTemplate jdbc;
    public JdbcLevel2OrganizationDirectory(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public String activeContact(String org) {
        var contacts = jdbc.queryForList("SELECT request_email FROM level2_inspector_allowlist WHERE name=? AND active=TRUE FOR SHARE",
                String.class, org.strip());
        if (contacts.isEmpty()) {
            throw new InvalidEventPayloadException("Level 2 organisation unavailable; inspect the restricted DLQ");
        }
        return contacts.getFirst();
    }
}
