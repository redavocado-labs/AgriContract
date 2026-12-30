package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationInvitation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

// Every state change happens under the organization's row lock (OrganizationRepository.lockById).
public interface OrganizationInvitationRepository {

    // Insert or update. Caller's transaction.
    void save(OrganizationInvitation invitation);

    Optional<OrganizationInvitation> findById(String invitationId);

    // The organization to lock before the invitation is read; loads no entity, so the read after the lock is fresh.
    Optional<String> organizationIdOf(String invitationId);

    List<OrganizationInvitation> findByOrganization(String organizationId);

    // email: normalized.
    List<OrganizationInvitation> findByEmail(String email);

    // A PENDING invitation of this address that has not ended.
    boolean existsOpen(String organizationId, String email, Instant now);
}
