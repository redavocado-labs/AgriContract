package com.agricontract.contract.infrastructure.persistence.termination;

import com.agricontract.contract.domain.repository.TerminationChallengeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/** termination_otp (V40): insert once with its challenge. */
@Repository
@RequiredArgsConstructor
public class JdbcTerminationChallengeRepository implements TerminationChallengeRepository {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(UUID otpId, String basisId) {
        jdbc.update("INSERT INTO termination_otp (otp_id, basis_id) VALUES (?, ?)", otpId.toString(), basisId);
    }

    @Override
    public Optional<String> findBasisId(UUID otpId) {
        return jdbc.queryForList("SELECT basis_id FROM termination_otp WHERE otp_id = ?", String.class,
                otpId.toString()).stream().findFirst();
    }
}
