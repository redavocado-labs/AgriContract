package com.agricontract.contract.infrastructure.feign;

/** What contract-service reads of user-service PartyDetailsResponse. */
public record OrganizationPartyDetails(String address) {
    @Override
    public String toString() {
        return "OrganizationPartyDetails[]";
    }
}
