package com.agricontract.escrow.domain.model;

import java.time.Instant;

/** The parties of a contract escrow holds money for, as contract.signed named them. */
public record EscrowContract(String contractId, String buyerId, String sellerId, Instant createdAt) {
}
