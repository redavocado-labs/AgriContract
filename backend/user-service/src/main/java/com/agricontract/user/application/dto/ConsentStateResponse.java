package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.ConsentRecord;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;

import java.time.Instant;

/** Contract ConsentState: granted is false when it was never granted or last withdrawn. */
public record ConsentStateResponse(ConsentCode code, ConsentScopeType scopeType, String scopeId, boolean granted,
                                   String consentRecordId, String statementVersion, String organizationId,
                                   Instant changedAt, String changedByUserId) {

    public static ConsentStateResponse from(ConsentRecord record) {
        return new ConsentStateResponse(record.code(), record.code().scopeType(), record.scopeId(), record.granted(),
                record.consentRecordId(), record.statementVersion(), record.organizationId(), record.recordedAt(),
                record.actorUserId());
    }

    public static ConsentStateResponse neverGiven(ConsentCode code, String scopeId) {
        return new ConsentStateResponse(code, code.scopeType(), scopeId, false, null, null, null, null, null);
    }
}
