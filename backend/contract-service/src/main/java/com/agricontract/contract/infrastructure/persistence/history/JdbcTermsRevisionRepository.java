package com.agricontract.contract.infrastructure.persistence.history;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.history.TermsRevision;
import com.agricontract.contract.domain.repository.TermsRevisionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

/** contract_terms_revision (V42). */
@Repository
@RequiredArgsConstructor
public class JdbcTermsRevisionRepository implements TermsRevisionRepository {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(TermsRevision r) {
        jdbc.update("INSERT INTO contract_terms_revision (revision_id, contract_id, terms_version, revised_by,"
                        + " revised_at, previous_terms, revised_terms) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), r.contractId(), r.termsVersion(), r.revisedBy().name(),
                Timestamp.from(r.revisedAt()), r.previousTerms(), r.revisedTerms());
    }

    @Override
    public List<TermsRevision> findByContractId(String contractId) {
        return jdbc.query("SELECT * FROM contract_terms_revision WHERE contract_id = ? ORDER BY terms_version DESC",
                (rs, n) -> new TermsRevision(rs.getString("contract_id"), rs.getInt("terms_version"),
                        SignerRole.valueOf(rs.getString("revised_by")), rs.getTimestamp("revised_at").toInstant(),
                        rs.getString("previous_terms"), rs.getString("revised_terms")), contractId);
    }
}
