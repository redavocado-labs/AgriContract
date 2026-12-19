package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.KycResubmissionJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KycResubmissionJpaRepository
        extends JpaRepository<KycResubmissionJpaEntity, KycResubmissionJpaEntity.Key> {
}
