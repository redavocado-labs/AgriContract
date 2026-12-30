package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.ConsentRecord;
import com.agricontract.user.domain.model.vo.ConsentAction;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;

import java.time.Instant;

public record ConsentRecordResponse(String consentRecordId, ConsentCode code, ConsentScopeType scopeType,
                                    String scopeId, ConsentAction action, String statementVersion,
                                    String statementHash, String actorUserId, String organizationId,
                                    Instant recordedAt) {

    public static ConsentRecordResponse from(ConsentRecord record) {
        return new ConsentRecordResponse(record.consentRecordId(), record.code(), record.code().scopeType(),
                record.scopeId(), record.action(), record.statementVersion(), record.statementHash(),
                record.actorUserId(), record.organizationId(), record.recordedAt());
    }
}
