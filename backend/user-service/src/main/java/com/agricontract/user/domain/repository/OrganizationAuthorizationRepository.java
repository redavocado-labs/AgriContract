package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

// Every state change happens under the organization's row lock (OrganizationRepository.lockById).
public interface OrganizationAuthorizationRepository {

    // Insert or update. Caller's transaction.
    void save(OrganizationAuthorization authorization);

    Optional<OrganizationAuthorization> findById(String authorizationId);

    Optional<OrganizationAuthorization> findByReview(String reviewId);

    List<OrganizationAuthorization> findByOrganization(String organizationId);

    // Latest end first.
    List<OrganizationAuthorization> findActiveByMember(String organizationId, String memberUserId);

    boolean existsInReview(String organizationId, String memberUserId);

    // ACTIVE letters ending at or before this time, the ended ones included, soonest first.
    List<Ending> findActiveEndingBy(Instant until);

    // One reminder per letter and stage; false when it was already recorded. Caller's transaction.
    boolean recordReminder(String authorizationId, LicenceReminderStage stage, Instant sentAt);

    record Ending(String authorizationId, String organizationId) {
    }
}
