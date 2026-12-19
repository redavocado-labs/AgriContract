package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.ListingChanged;
import com.agricontract.rfq.application.port.ProcessedEvents;
import com.agricontract.rfq.application.port.TransactionRunner;
import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.repository.RfqRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * listing.changed (thin event): re-check that listing for every OPEN RFQ of its coffee type, reading it again from
 * product-service. Re-scoring is idempotent and introductions are unique per seller, so the eventId is marked only
 * after all RFQs are done; a failure throws and the delivery is retried, a replay is skipped.
 */
@Service
@RequiredArgsConstructor
public class HandleListingChanged {

    static final String CONSUMER = "rfq-svc.listing.changed";

    private final RfqRepository rfqs;
    private final MatchRfq matcher;
    private final ProcessedEvents processed;
    private final TransactionRunner transactions;

    public void handle(ListingChanged event) {
        if (transactions.inTransaction(() -> processed.isProcessed(CONSUMER, event.eventId()))) {
            return;
        }
        CoffeeType coffeeType = CoffeeType.valueOf(event.coffeeType());
        List<UUID> open = transactions.inTransaction(() -> rfqs.findOpenIds(coffeeType));
        for (UUID rfqId : open) {
            matcher.rematchListing(rfqId, event.listingId(), event.correlationId());
        }
        transactions.run(() -> processed.markProcessed(CONSUMER, event.eventId(), "listing.changed"));
    }
}
