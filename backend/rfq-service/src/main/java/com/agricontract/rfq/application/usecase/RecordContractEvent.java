package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.ContractEvent;
import com.agricontract.rfq.application.port.ContractLinkStore;
import com.agricontract.rfq.application.port.ContractLinkStore.Stage;
import com.agricontract.rfq.application.port.ProcessedEvents;
import com.agricontract.rfq.application.port.TransactionRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Design §5: contract.created (with rfqId) links an offer to its RFQ; contract.signed, .withdrawn, .terminated and
 * .activation_failed move it. Only contract.created names the RFQ, so the others are recorded by contractId and
 * count once the link exists, whatever order they arrive in. Dedupe by eventId in the same transaction.
 */
@Service
@RequiredArgsConstructor
public class RecordContractEvent {

    private final ContractLinkStore links;
    private final ProcessedEvents processed;
    private final TransactionRunner transactions;

    public void record(ContractEvent event) {
        Stage stage = switch (event.eventType()) {
            case "contract.created" -> Stage.OFFERED;
            case "contract.signed" -> Stage.SIGNED;
            case "contract.withdrawn", "contract.terminated", "contract.activation_failed" -> Stage.ENDED;
            default -> throw new IllegalArgumentException("Unexpected contract event type");
        };
        transactions.run(() -> {
            if (!processed.markProcessed("rfq-svc." + event.eventType(), event.eventId(), event.eventType())) {
                return;
            }
            links.apply(event.contractId(), event.rfqId(), event.quantityKg(), stage);
        });
    }
}
