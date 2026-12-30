package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.BusinessType;

/** Business type as a request spells it, so request DTOs do not expose the domain enum (#881). */
public enum BusinessTypeParam {
    COMPANY,
    COOPERATIVE,
    HOUSEHOLD,
    INDIVIDUAL;

    /** @return null for null: an optional field that was not sent */
    public static BusinessType toDomain(BusinessTypeParam param) {
        return param == null ? null : BusinessType.valueOf(param.name());
    }
}
