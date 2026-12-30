package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.Role;

/** The trading roles, for a filter that takes no staff role. */
public enum TradingRoleParam {
    BUYER,
    SELLER;

    /** @return null for null: an optional filter that was not sent */
    public static Role toRole(TradingRoleParam param) {
        return param == null ? null : Role.valueOf(param.name());
    }
}
