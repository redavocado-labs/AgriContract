package com.agricontract.user.application.dto;

// What a contract prints about a party (contract PartySnapshot, D143): no bank account, no representative.
public record PartyDetailsResponse(String organizationId, String organizationType, String legalName, String taxCode,
                                   String address) {
}
