package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commission;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commissions;
import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class JdbcLevel2Commissions implements Commissions {
    private final JdbcTemplate jdbc;
    public JdbcLevel2Commissions(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public void insert(Commission c) {
        var v = c.verification();
        jdbc.update("""
                INSERT INTO level2_inspection_commission
                (commission_id,contract_id,org,status,requested_at,org_verification_type,
                 verification_reference,verified_by_arbitrator_id,verified_at)
                VALUES (?,?,?,'REQUESTED',?,?,?,?,?)
                """, c.id(), c.contractId(), c.org(), Timestamp.from(c.requestedAt()), v.type().name(),
                v.reference(), v.verifiedBy(), v.verifiedAt() == null ? null : Timestamp.from(v.verifiedAt()));
    }
}
