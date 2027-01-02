package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.repository.PhoneVerificationChallengeRepository;
import com.agricontract.user.infrastructure.persistence.mapper.PhoneVerificationChallengeMapper;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PhoneVerificationChallengeRepositoryImpl implements PhoneVerificationChallengeRepository {

    private final PhoneVerificationChallengeJpaRepository jpaRepository;
    private final PhoneVerificationChallengeMapper mapper;

    @Override
    public Optional<PhoneVerificationChallenge> findByUserIdForUpdate(String userId) {
        return jpaRepository.findByUserIdForUpdate(userId).map(mapper::toDomain);
    }

    @Override
    public Optional<PhoneVerificationChallenge> findByUserId(String userId) {
        return jpaRepository.findById(userId).map(mapper::toDomain);
    }

    @Override
    public void save(PhoneVerificationChallenge challenge) {
        // userId is the primary key, so this replaces the user's previous challenge.
        try {
            jpaRepository.saveAndFlush(mapper.toJpaEntity(challenge));
        } catch (DataIntegrityViolationException firstCodeRace) {
            // Two first requests at once: before register there is no row to lock, so the primary key let one in.
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.RESEND_TOO_SOON,
                    "a code is being sent; try again shortly");
        }
    }

    @Override
    public void deleteByUserId(String userId) {
        jpaRepository.deleteById(userId);
    }

    @Override
    public void expireIfCode(String userId, String codeHash, Instant now) {
        jpaRepository.expireIfCode(userId, codeHash, now);
    }
}
