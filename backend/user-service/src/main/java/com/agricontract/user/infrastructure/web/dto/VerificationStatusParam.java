package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.VerificationStatus;

/** Verification status as a request spells it, so request DTOs do not expose the domain enum (#881). */
public enum VerificationStatusParam {
    PENDING,
    VERIFIED,
    REJECTED;

    /** @return null for null: an optional filter that was not sent */
    public static VerificationStatus toDomain(VerificationStatusParam param) {
        return param == null ? null : VerificationStatus.valueOf(param.name());
    }
}
