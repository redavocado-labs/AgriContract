package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingChangeType;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// #1180, D185: the event carries the correlationId of the request that caused it.
class OutboxListingChangePublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-20T03:00:00Z");
    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ProductDomainEventJpaRepository outbox = mock(ProductDomainEventJpaRepository.class);
    private final OutboxListingChangePublisher publisher =
            new OutboxListingChangePublisher(outbox, JSON, Clock.fixed(NOW, ZoneOffset.UTC));
    private final Listing listing = Listing.create(new ListingId("listing-1"), "seller-1",
            new ProductId("product-1"), "Ca phe Robusta", "https://cdn.test/cover.jpg", new BigDecimal("100"),
            new BigDecimal("10"), new BigDecimal("50000.00"), PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods());

    @Test
    void insideARequest_theEventCarriesItsCorrelationId() throws Exception {
        try (CorrelationIds.Scope ignored = CorrelationIds.open(CORRELATION_ID)) {
            publish();
        }

        JsonNode envelope = written();
        assertThat(envelope.get("correlationId").asText()).isEqualTo(CORRELATION_ID);
        assertThat(envelope.get("eventId").asText()).isNotEqualTo(CORRELATION_ID);
    }

    @Test
    void outsideARequest_theCorrelationIdIsTheEventsOwnId() throws Exception {
        publish();

        JsonNode envelope = written();
        assertThat(envelope.get("correlationId").asText()).isNotBlank().isEqualTo(envelope.get("eventId").asText());
    }

    private void publish() {
        publisher.changed(listing, ListingChangeType.UPDATED);
    }

    private JsonNode written() throws Exception {
        ArgumentCaptor<ProductDomainEventJpaEntity> row = ArgumentCaptor.forClass(ProductDomainEventJpaEntity.class);
        verify(outbox).save(row.capture());
        return JSON.readTree(row.getValue().getPayload());
    }
}
