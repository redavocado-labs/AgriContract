package com.agricontract.rfq.infrastructure;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.rfq.application.dto.ContractTotals;
import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.application.dto.MatchView;
import com.agricontract.rfq.application.usecase.RfqMapping;
import com.agricontract.rfq.domain.Fixtures;
import com.agricontract.rfq.domain.matching.MatchScore;
import com.agricontract.rfq.domain.matching.MatchScorer;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.infrastructure.messaging.OutboxRfqEventPublisher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * What rfq-service sends against the frozen contracts: the three rfq.* events (golden-flow-events.yaml) and
 * RfqResponse, RfqSummary and RfqMatchItem (supplementary-services-api.yaml).
 */
class ContractShapesTest {

    private static final Instant NOW = Instant.parse("2026-12-19T08:00:00Z");
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final EventEnvelopeCodec codec = new EventEnvelopeCodec();
    private final List<EventEnvelope> appended = new ArrayList<>();
    private final OutboxRfqEventPublisher publisher = new OutboxRfqEventPublisher(new OutboxWriter(null, codec) {
        @Override
        public void append(EventEnvelope envelope) {
            appended.add(envelope);
        }
    }, Clock.fixed(NOW, ZoneOffset.UTC));

    private static Rfq openRfq() {
        Rfq rfq = Rfq.draft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Fixtures.terms(List.of("66")),
                null, null, NOW);
        rfq.publish(NOW);
        return rfq;
    }

    private JsonNode last() throws Exception {
        return JSON.readTree(codec.toJson(appended.getLast()));
    }

    @Test
    void rfqEventsMatchTheFrozenSchemas() throws Exception {
        Rfq rfq = openRfq();
        publisher.listingIntroduced(new Introduction(UUID.randomUUID(), rfq.rfqId(), 1, rfq.buyerOrganizationId(),
                UUID.randomUUID(), UUID.randomUUID(), "93.333333333333", NOW), "corr-1");
        FrozenSchemas.assertEvent("rfqListingIntroduced", last());

        rfq.edit(Fixtures.terms(), null, NOW.plusSeconds(60));
        publisher.updated(rfq, null);
        FrozenSchemas.assertEvent("rfqUpdated", last());

        rfq.close(NOW.plusSeconds(120));
        publisher.closed(rfq, "corr-2");
        FrozenSchemas.assertEvent("rfqClosed", last());
    }

    @Test
    void rfqResponseAndSummaryMatchTheFrozenSchemas() throws Exception {
        Rfq draft = Rfq.draft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Fixtures.terms(), null, null,
                NOW);
        FrozenSchemas.assertSupplementary("RfqResponse", JSON.valueToTree(view(draft, null)));
        Rfq open = openRfq();
        FrozenSchemas.assertSupplementary("RfqResponse", JSON.valueToTree(view(open, 3)));
        FrozenSchemas.assertSupplementary("RfqSummary", JSON.valueToTree(RfqMapping.summary(open)));
    }

    @Test
    void matchItemMatchesTheFrozenSchema() throws Exception {
        Rfq rfq = openRfq();
        var listing = Fixtures.perfect();
        MatchScore score = new MatchScorer().score(rfq.terms(), listing);
        MatchView view = new MatchView(listing.listingId(), listing.listingVersionToken(),
                listing.sellerOrganizationId(), null,
                new MatchView.Listing(listing.productName(), "ROBUSTA", null, "50000.00", listing.quantityAvailable(),
                        listing.minOrderQuantity(), listing.estimatedAvailabilityDate(), listing.plotProvinceCodes(),
                        listing.eudrStatus()),
                new MatchView.Reputation(90, false), score.exact(), score.displayScore(),
                score.criteria().stream().map(c -> new MatchView.Criterion(c.criterion().name(),
                        c.criterion().maxPoints(), c.points(), c.detail())).toList(), 1, true, null);
        FrozenSchemas.assertSupplementary("RfqMatchItem", JSON.valueToTree(view));
    }

    private static Object view(Rfq rfq, Integer matchCount) {
        return RfqMapping.view(rfq, matchCount, ContractTotals.NONE, false);
    }
}
