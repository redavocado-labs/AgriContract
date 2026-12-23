package com.agricontract.contract.domain.repository;

import java.util.Optional;
import java.util.UUID;

/** termination_otp (V40): the proposal or the fault decision a termination code was sent for. */
public interface TerminationChallengeRepository {

    void insert(UUID otpId, String basisId);

    Optional<String> findBasisId(UUID otpId);
}
