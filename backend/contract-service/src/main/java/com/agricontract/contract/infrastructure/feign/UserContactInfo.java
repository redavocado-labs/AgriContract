package com.agricontract.contract.infrastructure.feign;

/** What getCounterpartyContact reads of InternalUserInfoResponse. phone is null until user-service returns it (#1186). */
public record UserContactInfo(String organizationName, String phone) {
    @Override
    public String toString() {
        return "UserContactInfo[organizationName=" + organizationName + "]";
    }
}
