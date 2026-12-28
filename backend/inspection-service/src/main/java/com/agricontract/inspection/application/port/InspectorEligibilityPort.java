package com.agricontract.inspection.application.port;

import com.agricontract.inspection.domain.model.InspectorEligibility;
import java.time.Instant;
import java.util.List;

public interface InspectorEligibilityPort {
    InspectorEligibility load(String authenticatedUserId);
    List<EligibleInspector> loadEligibleInspectors();
    String loadInspectorEmail(String userId);
    AssignmentRecipient loadAssignmentRecipient(String userId);

    record EligibleInspector(String userId, Instant authorizationExpiresAt) {
        public boolean licensedPast(Instant deadline) {
            return authorizationExpiresAt == null || authorizationExpiresAt.isAfter(deadline);
        }
    }

    record AssignmentRecipient(String email, InspectorEligibility eligibility) {}
    /** Null only for an explicit absent organisation in the authoritative profile. */
    String loadInspectorOrganizationName(String userId);
}
