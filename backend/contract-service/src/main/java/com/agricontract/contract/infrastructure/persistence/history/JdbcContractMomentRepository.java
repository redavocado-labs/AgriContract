package com.agricontract.contract.infrastructure.persistence.history;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.repository.ContractMomentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;

/** contract_moment (V42). */
@Repository
@RequiredArgsConstructor
public class JdbcContractMomentRepository implements ContractMomentRepository {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(ContractMoment m) {
        jdbc.update("INSERT INTO contract_moment (contract_id, moment_type, actor, milestone_index, amount,"
                        + " occurred_at) VALUES (?, ?, ?, ?, ?, ?)", m.contractId(), m.type().name(),
                m.actor() == null ? "SYSTEM" : m.actor().name(), m.milestoneIndex(),
                m.amount() == null ? null : m.amount().value(), Timestamp.from(m.occurredAt()));
    }

    @Override
    public java.util.Optional<ContractMoment> findEnding(String contractId) {
        return jdbc.query("SELECT moment_type, actor, occurred_at FROM contract_moment WHERE contract_id = ?"
                + " AND moment_type <> 'FUNDING_FAILED' ORDER BY occurred_at DESC, moment_id DESC LIMIT 1", (rs, n) -> {
            String actor = rs.getString("actor");
            return ContractMoment.ended(contractId, ContractMoment.Type.valueOf(rs.getString("moment_type")),
                    "SYSTEM".equals(actor) ? null : SignerRole.valueOf(actor),
                    rs.getTimestamp("occurred_at").toInstant());
        }, contractId).stream().findFirst();
    }
}
