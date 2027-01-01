package com.agricontract.contract.infrastructure.persistence.history;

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
}
