package com.agricontract.reputation.application.dto;

import java.util.UUID;

public record PairId(UUID buyerId, UUID sellerId) {}
