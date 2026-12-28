package com.agricontract.inspection.application.port;

import java.util.Optional;

public interface OrganizationMemberships {
    record Membership(String organizationId, boolean suspended) {}
    Optional<Membership> find(String userId);
}
