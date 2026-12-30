package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;

import java.util.UUID;

public record SetConsentCommand(String userId, UUID idempotencyKey, ConsentCode code, ConsentScopeType scopeType,
                                String scopeId, boolean granted, String statementVersion,
                                String presentedStatementHash) {
}
