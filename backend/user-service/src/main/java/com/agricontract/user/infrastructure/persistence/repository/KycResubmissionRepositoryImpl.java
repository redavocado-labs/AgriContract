package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.repository.KycResubmissionRepository;
import com.agricontract.user.infrastructure.persistence.entity.KycResubmissionJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Repository
@RequiredArgsConstructor
public class KycResubmissionRepositoryImpl implements KycResubmissionRepository {

    private final KycResubmissionJpaRepository jpaRepository;

    @Override
    public boolean exists(String userId, String idempotencyKey) {
        return jpaRepository.existsById(new KycResubmissionJpaEntity.Key(userId, idempotencyKey));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(String userId, String idempotencyKey, Instant resubmittedAt) {
        jpaRepository.saveAndFlush(new KycResubmissionJpaEntity(
                new KycResubmissionJpaEntity.Key(userId, idempotencyKey), resubmittedAt));
    }
}
