package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.Membership;
import java.util.Optional;
import java.util.UUID;

/** user-service getOrganizationMembershipInternal. Empty for "not a member"; DependencyUnavailableException otherwise. */
public interface MembershipPort {
    Optional<Membership> find(UUID userId);
}
