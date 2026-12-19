package com.agricontract.rfq.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.rfq.application.dto.ContractEvent;
import com.agricontract.rfq.application.dto.ContractTotals;
import com.agricontract.rfq.application.port.ContractLinkStore;
import com.agricontract.rfq.application.port.ProcessedEvents;
import com.agricontract.rfq.application.usecase.RecordContractEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecordContractEventTest {

    private final List<String> applied = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final RecordContractEvent record = new RecordContractEvent(new ContractLinkStore() {
        public void apply(UUID c, UUID r, BigDecimal q, Stage s) { applied.add(s + ":" + r + ":" + q); }
        public ContractTotals totals(UUID rfqId) { return ContractTotals.NONE; }
        public Map<UUID, ContractTotals> totals(Collection<UUID> ids) { return Map.of(); }
    }, new ProcessedEvents() {
        public boolean markProcessed(String consumer, UUID id, String type) { return seen.add(consumer + id); }
        public boolean isProcessed(String consumer, UUID id) { return seen.contains(consumer + id); }
    }, new InMemory.Transactions());

    @Test
    void replayOfTheSameEventIsCountedOnce() {
        ContractEvent created = new ContractEvent(UUID.randomUUID(), "contract.created", UUID.randomUUID(),
                UUID.randomUUID(), new BigDecimal("2000"));
        record.record(created);
        record.record(created);
        assertThat(applied).hasSize(1).first().asString().startsWith("OFFERED:");
    }

    @Test
    void eachContractEventMapsToItsStage() {
        UUID contract = UUID.randomUUID();
        record.record(new ContractEvent(UUID.randomUUID(), "contract.signed", contract, null, BigDecimal.TEN));
        record.record(new ContractEvent(UUID.randomUUID(), "contract.terminated", contract, null, null));
        record.record(new ContractEvent(UUID.randomUUID(), "contract.withdrawn", contract, null, BigDecimal.TEN));
        record.record(new ContractEvent(UUID.randomUUID(), "contract.activation_failed", contract, null, BigDecimal.TEN));
        assertThat(applied).extracting(s -> s.substring(0, s.indexOf(':')))
                .containsExactly("SIGNED", "ENDED", "ENDED", "ENDED");
    }
}
