package com.agricontract.reputation.infrastructure.persistence;

import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.port.PairRiskState;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Unavailable;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Replaced by #270's authoritative adapter; never asserts a pair is clear or elevated. */
@Configuration
public class UnavailablePairRiskState {
    @Bean @ConditionalOnMissingBean(PairRiskState.class)
    public PairRiskState pairRiskState() {
        return new PairRiskState() {
            @Override public Pair requireElevated(UUID buyerId, UUID sellerId) { throw unavailable(); }
            @Override public void clear(UUID buyerId, UUID sellerId) { throw unavailable(); }
            @Override public GovernanceActionStore.Page<Pair> listElevated(int page, int size) { throw unavailable(); }
        };
    }
    private static Unavailable unavailable() { return new Unavailable("Pair risk state is not installed"); }
}
