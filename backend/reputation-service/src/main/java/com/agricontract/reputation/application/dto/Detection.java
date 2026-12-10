package com.agricontract.reputation.application.dto;

import java.time.Instant;
import java.util.UUID;

public record Detection(UUID eventId, PairId pair, Instant detectedAt, int contractCount) {}
