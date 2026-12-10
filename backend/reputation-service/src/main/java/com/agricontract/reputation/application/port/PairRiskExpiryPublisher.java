package com.agricontract.reputation.application.port;

import com.agricontract.reputation.application.dto.PairId;
import java.time.Instant;

public interface PairRiskExpiryPublisher {
    void publish(PairId pair, Instant clearedAt, String correlationId);
}
