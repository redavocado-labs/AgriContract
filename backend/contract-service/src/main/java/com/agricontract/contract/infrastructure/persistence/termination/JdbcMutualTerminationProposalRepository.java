package com.agricontract.contract.infrastructure.persistence.termination;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.repository.MutualTerminationProposalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;

/** mutual_termination_proposal (V31): insert once, then only confirmed_at. */
@Repository
@RequiredArgsConstructor
public class JdbcMutualTerminationProposalRepository implements MutualTerminationProposalRepository {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(MutualTerminationProposal p) {
        jdbc.update("INSERT INTO mutual_termination_proposal (proposal_id, contract_id, proposed_by, proposed_at,"
                        + " expires_at, proposal_number, confirmed_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                p.proposalId(), p.contractId(), p.proposedBy().name(), Timestamp.from(p.proposedAt()),
                Timestamp.from(p.expiresAt()), p.proposalNumber(),
                p.confirmedAt() == null ? null : Timestamp.from(p.confirmedAt()));
    }

    @Override
    public List<MutualTerminationProposal> findByContractId(String contractId) {
        return jdbc.query("SELECT * FROM mutual_termination_proposal WHERE contract_id = ?"
                + " ORDER BY proposed_at, proposal_id", (rs, n) -> {
            Timestamp confirmed = rs.getTimestamp("confirmed_at");
            return new MutualTerminationProposal(rs.getString("proposal_id"), rs.getString("contract_id"),
                    SignerRole.valueOf(rs.getString("proposed_by")), rs.getTimestamp("proposed_at").toInstant(),
                    rs.getTimestamp("expires_at").toInstant(), rs.getInt("proposal_number"),
                    confirmed == null ? null : confirmed.toInstant());
        }, contractId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void markConfirmed(MutualTerminationProposal confirmed) {
        int updated = jdbc.update("UPDATE mutual_termination_proposal SET confirmed_at = ?"
                        + " WHERE proposal_id = ? AND confirmed_at IS NULL",
                Timestamp.from(confirmed.confirmedAt()), confirmed.proposalId());
        if (updated != 1) {
            throw new IllegalStateException("Proposal " + confirmed.proposalId() + " was already confirmed");
        }
    }
}
