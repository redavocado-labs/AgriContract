package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.RepresentativeRequestJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RepresentativeRequestJpaRepository extends JpaRepository<RepresentativeRequestJpaEntity, String> {
    Optional<RepresentativeRequestJpaEntity> findByReviewId(String reviewId);
}
