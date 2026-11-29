package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.dto.Level2Operations.Organisation;
import com.agricontract.inspection.application.dto.Level2Operations.Write;

public interface Level2OrganisationIdempotency {
    /** Retains the published operation + canonical JSON fingerprint and persisted response representation. */
    String fingerprint(String operation, Write command);
    Claim claim(String actorId, String key, String hash);
    void complete(String actorId, String key, Organisation response);
    record Claim(String requestHash, Organisation response) { }
}
