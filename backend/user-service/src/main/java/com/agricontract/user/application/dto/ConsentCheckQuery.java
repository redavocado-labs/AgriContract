package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;

/** One item of checkConsentInternal. */
public record ConsentCheckQuery(ConsentCode code, ConsentScopeType scopeType, String scopeId) {
}
