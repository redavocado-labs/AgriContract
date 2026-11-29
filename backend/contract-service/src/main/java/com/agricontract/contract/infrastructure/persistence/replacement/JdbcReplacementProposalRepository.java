package com.agricontract.contract.infrastructure.persistence.replacement;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.repository.ReplacementProposalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** contract_replacement_proposal (V36): insert once, then only confirmed_at and closed_at. */
@Repository
@RequiredArgsConstructor
public class JdbcReplacementProposalRepository implements ReplacementProposalRepository {
    private static final RowMapper<ReplacementProposal> ROW = (rs, n) -> new ReplacementProposal(
            rs.getString("replacement_contract_id"), rs.getString("contract_id"),
            SignerRole.valueOf(rs.getString("proposed_by")), rs.getTimestamp("proposed_at").toInstant(),
            rs.getTimestamp("expires_at").toInstant(), rs.getInt("proposal_number"),
            instant(rs.getTimestamp("confirmed_at")), instant(rs.getTimestamp("closed_at")));

    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(ReplacementProposal p) {
        jdbc.update("INSERT INTO contract_replacement_proposal (replacement_contract_id, contract_id, proposed_by,"
                        + " proposed_at, expires_at, proposal_number, confirmed_at, closed_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                p.replacementContractId(), p.contractId(), p.proposedBy().name(), Timestamp.from(p.proposedAt()),
                Timestamp.from(p.expiresAt()), p.proposalNumber(), timestamp(p.confirmedAt()),
                timestamp(p.closedAt()));
    }

    @Override
    public List<ReplacementProposal> findByContractId(String contractId) {
        return jdbc.query("SELECT * FROM contract_replacement_proposal WHERE contract_id = ?"
                + " ORDER BY proposed_at, replacement_contract_id", ROW, contractId);
    }

    @Override
    public Optional<ReplacementProposal> findByReplacementContractId(String replacementContractId) {
        return jdbc.query("SELECT * FROM contract_replacement_proposal WHERE replacement_contract_id = ?", ROW,
                replacementContractId).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void markConfirmed(ReplacementProposal confirmed) {
        int updated = jdbc.update("UPDATE contract_replacement_proposal SET confirmed_at = ?"
                        + " WHERE replacement_contract_id = ? AND confirmed_at IS NULL AND closed_at IS NULL",
                Timestamp.from(confirmed.confirmedAt()), confirmed.replacementContractId());
        if (updated != 1) {
            throw new IllegalStateException("Replacement proposal " + confirmed.replacementContractId()
                    + " was already confirmed or closed");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void close(String replacementContractId, Instant at) {
        jdbc.update("UPDATE contract_replacement_proposal SET closed_at = ?"
                + " WHERE replacement_contract_id = ? AND closed_at IS NULL", Timestamp.from(at), replacementContractId);
    }

    @Override
    public List<String> findExpiredDraftIds(Instant now, int limit) {
        return jdbc.queryForList("SELECT replacement_contract_id FROM contract_replacement_proposal"
                + " WHERE closed_at IS NULL AND expires_at <= ? ORDER BY expires_at LIMIT ?", String.class,
                Timestamp.from(now), limit);
    }

    private static Timestamp timestamp(Instant at) {
        return at == null ? null : Timestamp.from(at);
    }

    private static Instant instant(Timestamp at) {
        return at == null ? null : at.toInstant();
    }
}
