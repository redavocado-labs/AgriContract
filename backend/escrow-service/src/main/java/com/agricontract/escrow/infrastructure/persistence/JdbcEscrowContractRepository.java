package com.agricontract.escrow.infrastructure.persistence;

import com.agricontract.escrow.domain.model.EscrowContract;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class JdbcEscrowContractRepository implements EscrowContractRepository {

    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(EscrowContract contract) {
        jdbc.update("INSERT INTO escrow_contract (contract_id, buyer_id, seller_id, created_at) VALUES (?, ?, ?, ?)",
                contract.contractId(), contract.buyerId(), contract.sellerId(), Timestamp.from(contract.createdAt()));
    }

    @Override
    public Optional<EscrowContract> find(String contractId) {
        return jdbc.query("SELECT contract_id, buyer_id, seller_id, created_at FROM escrow_contract WHERE contract_id = ?",
                (rs, n) -> new EscrowContract(rs.getString("contract_id"), rs.getString("buyer_id"),
                        rs.getString("seller_id"), rs.getTimestamp("created_at").toInstant()), contractId)
                .stream().findFirst();
    }

    @Override
    public List<String> findIdsBySeller(String userId) {
        return jdbc.queryForList("SELECT contract_id FROM escrow_contract WHERE seller_id = ?", String.class, userId);
    }

    @Override
    public List<String> findWithSeizurePaidToOther(String userId) {
        return jdbc.queryForList("""
                SELECT c.contract_id
                FROM escrow_contract c
                WHERE (c.buyer_id = ? OR c.seller_id = ?)
                  AND EXISTS (SELECT 1
                              FROM remedy_leg l
                              JOIN remedy_decision d ON d.remedy_decision_id = l.remedy_decision_id
                              WHERE l.contract_id = c.contract_id
                                AND d.status = 'ACCEPTED'
                                AND l.entry_type IN ('DEPOSIT_FORFEITURE', 'CONTRACTUAL_PENALTY', 'DAMAGES_COMPENSATION')
                                AND l.user_id <> ?)
                ORDER BY c.contract_id
                """, String.class, userId, userId, userId);
    }
}
