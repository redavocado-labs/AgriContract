package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.OrganizationDirectory;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Verification;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.VerificationType;
import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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
    @Override public void rememberBoa(String org, Verification decision) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("BoA decision requires a transaction");
        if (decision.type() != VerificationType.BOA_VERIFIED) throw new IllegalArgumentException("BoA decision required");
        jdbc.update("""
                INSERT INTO level2_inspector_allowlist
                  (org, verification_type, verification_reference, verified_by_arbitrator_id, verified_at)
                VALUES (?, 'BOA_VERIFIED', ?, ?, ?)
                ON DUPLICATE KEY UPDATE org = level2_inspector_allowlist.org
                """, org, decision.reference(), decision.verifiedBy(), Timestamp.from(decision.verifiedAt()));
    }
}
