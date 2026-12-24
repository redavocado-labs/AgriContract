package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.OrganizationApplicationStatus;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationApplicationJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrganizationApplicationJpaRepository extends JpaRepository<OrganizationApplicationJpaEntity, String> {

    List<OrganizationApplicationJpaEntity> findByApplicantUserIdOrderBySubmittedAtDescApplicationIdDesc(
            String applicantUserId);

    boolean existsByApplicantUserIdAndStatusIn(String applicantUserId,
                                               Collection<OrganizationApplicationStatus> statuses);

    boolean existsByTaxCodeAndApplicantUserIdNot(String taxCode, String applicantUserId);

    // The column's collation ignores case.
    boolean existsByLegalRepresentativeContactAndTaxCodeNot(String contact, String taxCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from OrganizationApplicationJpaEntity a where a.applicationId = :id")
    Optional<OrganizationApplicationJpaEntity> findByIdForUpdate(@Param("id") String applicationId);
}
