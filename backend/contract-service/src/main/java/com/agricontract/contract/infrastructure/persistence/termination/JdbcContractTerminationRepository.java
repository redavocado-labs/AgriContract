package com.agricontract.contract.infrastructure.persistence.termination;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.termination.ContractTermination;
import com.agricontract.contract.domain.model.termination.TerminationType;
import com.agricontract.contract.domain.repository.ContractTerminationRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/** contract_termination (V30): insert once, read by its remedy decision. */
@Repository
@RequiredArgsConstructor
public class JdbcContractTerminationRepository implements ContractTerminationRepository {
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(ContractTermination t) {
        jdbc.update("INSERT INTO contract_termination (remedy_decision_id, contract_id, termination_type, requested_by,"
                        + " attribution_decision_id, breach_case_id, affected_milestone_ids, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                t.remedyDecisionId(), t.contractId(), t.terminationType().name(), t.requestedBy().name(),
                t.attributionDecisionId(), t.breachCaseId(), write(t.affectedMilestoneIds()),
                Timestamp.from(t.createdAt()));
    }

    @Override
    public Optional<ContractTermination> findByRemedyDecisionId(String remedyDecisionId) {
        return jdbc.query("SELECT * FROM contract_termination WHERE remedy_decision_id = ?",
                (rs, n) -> map(rs), remedyDecisionId).stream().findFirst();
    }

    private ContractTermination map(ResultSet rs) throws SQLException {
        return new ContractTermination(rs.getString("remedy_decision_id"), rs.getString("contract_id"),
                TerminationType.valueOf(rs.getString("termination_type")),
                SignerRole.valueOf(rs.getString("requested_by")), rs.getString("attribution_decision_id"),
                rs.getString("breach_case_id"), read(rs.getString("affected_milestone_ids")),
                rs.getTimestamp("created_at").toInstant());
    }

    private String write(List<String> ids) {
        try {
            return json.writeValueAsString(ids);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> read(String text) {
        try {
            return json.readValue(text, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
