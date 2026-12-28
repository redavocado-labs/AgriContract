package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.application.port.InspectionSnapshots;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcInspectionSnapshots implements InspectionSnapshots {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public JdbcInspectionSnapshots(JdbcTemplate jdbc, ObjectMapper json) { this.jdbc = jdbc; this.json = json; }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public void retain(Level15AssignmentRequestedCommand command) {
        try {
            String goods = command.goods() == null ? null : json.writeValueAsString(command.goods());
            jdbc.update("""
                    INSERT INTO inspection_request_snapshot(contract_id,milestone_id,buyer_organization_id,seller_organization_id,goods)
                    VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE
                    buyer_organization_id=VALUES(buyer_organization_id),
                    seller_organization_id=VALUES(seller_organization_id),
                    goods=VALUES(goods)
                    """, command.contractId(), command.milestoneId(), command.buyerOrganizationId(), command.sellerOrganizationId(), goods);
        } catch (JsonProcessingException invalid) { throw new IllegalStateException("Invalid stored inspection snapshot", invalid); }
    }
}
