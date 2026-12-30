package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.OrganizationApplicationStatus;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationApplicationJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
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

    // Applications of one organization are approved under its row lock, so decidedAt orders them.
    @Query("select a from OrganizationApplicationJpaEntity a, OrganizationReviewJpaEntity r"
            + " where r.applicationId = a.applicationId and r.existingOrganizationId = :organizationId"
            + " and a.status = com.agricontract.user.domain.model.vo.OrganizationApplicationStatus.APPROVED"
            + " order by a.decidedAt asc")
    List<OrganizationApplicationJpaEntity> findApprovedByOrganization(@Param("organizationId") String organizationId,
                                                                       Limit limit);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from OrganizationApplicationJpaEntity a where a.applicationId = :id")
    Optional<OrganizationApplicationJpaEntity> findByIdForUpdate(@Param("id") String applicationId);
}
