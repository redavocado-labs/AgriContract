package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.OrganizationProfileChangeJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OrganizationProfileChangeJpaRepository
        extends JpaRepository<OrganizationProfileChangeJpaEntity, String> {
    Optional<OrganizationProfileChangeJpaEntity> findByReviewId(String reviewId);
}
