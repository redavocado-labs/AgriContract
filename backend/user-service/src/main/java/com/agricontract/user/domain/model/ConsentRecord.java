package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.ConsentAction;
import com.agricontract.user.domain.model.vo.ConsentCode;

import java.time.Instant;
import java.util.Objects;

/**
 * One grant or withdrawal of a toggleable consent (design §12): never changed after it is written. organizationId is set
 * exactly when the consent belongs to an organization.
 */
public record ConsentRecord(String consentRecordId, ConsentCode code, String scopeId, ConsentAction action,
                            String statementVersion, String statementHash, String actorUserId, String organizationId,
                            Instant recordedAt) {

    public ConsentRecord {
        Objects.requireNonNull(consentRecordId, "consentRecordId");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(scopeId, "scopeId");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(statementVersion, "statementVersion");
        Objects.requireNonNull(statementHash, "statementHash");
        Objects.requireNonNull(actorUserId, "actorUserId");
        Objects.requireNonNull(recordedAt, "recordedAt");
        if (code.belongsToOrganization() != (organizationId != null)) {
            throw new IllegalArgumentException(code + " and its organization do not match");
        }
    }

    public boolean granted() {
        return action == ConsentAction.GRANTED;
    }
}
