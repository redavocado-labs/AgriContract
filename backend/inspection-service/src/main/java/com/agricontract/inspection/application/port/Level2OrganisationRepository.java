package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.dto.Level2Operations.Organisation;
import java.util.List;
import java.util.Optional;

public interface Level2OrganisationRepository {
    List<Organisation> list(boolean includeInactive);
    Optional<Organisation> findActive(String name);
    Optional<Organisation> findForUpdate(String organisationId);
    void insert(Organisation organisation);
    void update(Organisation organisation);
}
