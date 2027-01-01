package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.agricontract.product.testsupport.PlotFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// #1180, D185: the event carries the correlationId of the request that caused it.
class OutboxPlotEvidenceRequestPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-20T03:00:00Z");
    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ProductDomainEventJpaRepository outbox = mock(ProductDomainEventJpaRepository.class);
    private final OutboxPlotEvidenceRequestPublisher publisher =
            new OutboxPlotEvidenceRequestPublisher(outbox, JSON);
    private final PlotRegistryEntry plot = PlotRegistryEntry.register(new RegistryEntryId("plot-1"), "seller-1", "Ho A",
            PlotFixtures.point(), PlotSource.MANUAL_PIN, null, Province.DAK_LAK, NOW);
    private final PlotReview review = PlotReview.open(new PlotReviewId("review-1"), plot.getRegistryEntryId(),
            PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk(), NOW);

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
        PlotReviewDecision decision =
                review.decide(PlotReviewDecisionType.REQUEST_EVIDENCE, "Send the land paper", "operator-1", NOW);
        publisher.evidenceRequested(review, plot, "seller@example.com", decision);
    }

    private JsonNode written() throws Exception {
        ArgumentCaptor<ProductDomainEventJpaEntity> row = ArgumentCaptor.forClass(ProductDomainEventJpaEntity.class);
        verify(outbox).save(row.capture());
        return JSON.readTree(row.getValue().getPayload());
    }
}
