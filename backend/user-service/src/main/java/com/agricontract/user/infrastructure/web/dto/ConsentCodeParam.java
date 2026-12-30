package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.ConsentCode;

// Contract ConsentCode as a request value.
public enum ConsentCodeParam {
    TERMS_OF_USE,
    TAX_LOOKUP,
    RFQ_AUTO_INTRODUCTION,
    LISTING_AUTO_INTRODUCTION,
    SHARE_ORIGINAL_DOCUMENTS;

    public ConsentCode toDomain() {
        return ConsentCode.valueOf(name());
    }

    public static ConsentCode toDomain(ConsentCodeParam param) {
        return param == null ? null : param.toDomain();
    }
}
