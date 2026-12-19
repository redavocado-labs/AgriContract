package com.agricontract.rfq.application.dto;

/** SellerReputation: score null when the seller has no history yet. */
public record SellerReputation(Integer score, boolean locked) {
}
