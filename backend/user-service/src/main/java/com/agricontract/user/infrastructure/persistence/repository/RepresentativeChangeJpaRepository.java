package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.RepresentativeChangeJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RepresentativeChangeJpaRepository extends JpaRepository<RepresentativeChangeJpaEntity, String> {
    Optional<RepresentativeChangeJpaEntity> findByReviewId(String reviewId);
}
