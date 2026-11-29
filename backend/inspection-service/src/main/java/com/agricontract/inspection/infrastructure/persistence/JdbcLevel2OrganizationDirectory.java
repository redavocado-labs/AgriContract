package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.Level2OrganisationRepository;
import com.agricontract.inspection.application.dto.Level2Operations.Organisation;
import com.agricontract.inspection.application.exception.Level2OperationException;
import org.springframework.dao.DuplicateKeyException;
import java.sql.Timestamp;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.List;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.OrganizationDirectory;
import com.agricontract.inspection.application.exception.UnknownLevel2OrganisationException;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcLevel2OrganizationDirectory implements OrganizationDirectory,
        Level2OrganisationRepository {
    private final JdbcTemplate jdbc;
    public JdbcLevel2OrganizationDirectory(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public String commissionContact(String org) {
        var contacts = jdbc.queryForList("SELECT request_email FROM level2_inspector_allowlist WHERE name=? FOR SHARE",
                String.class, org.strip());
        if (contacts.isEmpty()) {
            throw new UnknownLevel2OrganisationException();
        }
        return contacts.getFirst();
    }

    @Override public List<Organisation> list(boolean includeInactive) {
        return jdbc.query("SELECT * FROM level2_inspector_allowlist" + (includeInactive ? "" : " WHERE active=TRUE") + " ORDER BY name", this::organisation);
    }
    @Override public Optional<Organisation> findActive(String name) {
        return jdbc.query("SELECT * FROM level2_inspector_allowlist WHERE name=? AND active=TRUE", this::organisation, name).stream().findFirst();
    }
    @Override public Optional<Organisation> findForUpdate(String id) {
        return jdbc.query("SELECT * FROM level2_inspector_allowlist WHERE organisation_id=? FOR UPDATE", this::organisation, id).stream().findFirst();
    }
    @Override public void insert(Organisation row) {
        try {
            jdbc.update("""
                    INSERT INTO level2_inspector_allowlist
                    (organisation_id,name,request_email,certificate_number,lookup_source,note,active,added_at)
                    VALUES (?,?,?,?,?,?,?,?)
                    """, row.organisationId(), row.name(), row.requestEmail(), row.certificateNumber(), row.lookupSource(),
                    row.note(), row.active(), Timestamp.from(row.addedAt()));
        } catch (DuplicateKeyException duplicate) {
            throw new Level2OperationException(
                    Level2OperationException.Code.LEVEL2_ORG_EXISTS);
        }
    }
    @Override public void update(Organisation row) {
        jdbc.update("""
                UPDATE level2_inspector_allowlist SET request_email=?,certificate_number=?,lookup_source=?,note=?,active=?
                WHERE organisation_id=?
                """, row.requestEmail(), row.certificateNumber(), row.lookupSource(), row.note(), row.active(), row.organisationId());
    }
    private Organisation organisation(ResultSet row, int index) throws SQLException {
        return new Organisation(row.getString("organisation_id"), row.getString("name"),
                row.getBoolean("active"), row.getString("request_email"), row.getString("certificate_number"), row.getString("lookup_source"),
                row.getString("note"), row.getTimestamp("added_at").toInstant());
    }
}
