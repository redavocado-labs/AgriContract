package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.Role;

/** Role as a request spells it, so request DTOs do not expose the domain enum (#881). */
public enum RoleParam {
    SELLER,
    BUYER,
    ADMIN,
    INSPECTOR,
    OPERATOR,
    ARBITRATOR;

    /** @return null for null: an optional filter that was not sent */
    public static Role toDomain(RoleParam param) {
        return param == null ? null : Role.valueOf(param.name());
    }
}
