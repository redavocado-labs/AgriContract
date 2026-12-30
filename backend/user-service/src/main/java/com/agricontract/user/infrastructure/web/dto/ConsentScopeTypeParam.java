package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.ConsentScopeType;

// Contract ConsentScopeType as a request value.
public enum ConsentScopeTypeParam {
    PLATFORM,
    ORGANIZATION_APPLICATION,
    RFQ,
    LISTING,
    CONTRACT;

    public ConsentScopeType toDomain() {
        return ConsentScopeType.valueOf(name());
    }
}
