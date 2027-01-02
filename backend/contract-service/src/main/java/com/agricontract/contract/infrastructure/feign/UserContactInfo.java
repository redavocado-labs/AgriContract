package com.agricontract.contract.infrastructure.feign;

/** What getCounterpartyContact reads of InternalUserInfoResponse. phone is null for an account without one. */
public record UserContactInfo(String organizationName, String phone) {
    @Override
    public String toString() {
        return "UserContactInfo[organizationName=" + organizationName + "]";
    }
}
