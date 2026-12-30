package com.agricontract.product.application.usecase;

import com.agricontract.product.infrastructure.persistence.repository.ProvinceBoundaryRepositoryImpl;
import com.agricontract.product.domain.repository.PlotReviewRepository.PlotOnShape;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.dto.DecidePlotReviewRequest;
import com.agricontract.product.application.dto.PlotReviewDetail;
import com.agricontract.product.application.dto.PlotReviewPage;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.EmailNotVerifiedException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.PlotReviewClosedException;
import com.agricontract.product.common.exception.UserProfileNotFoundException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.domain.model.vo.ForestClass;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.config.PlotReviewConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.agricontract.product.infrastructure.messaging.OutboxPlotEvidenceRequestPublisher;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ForestBaselineRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotFileRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.testsupport.PlotFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * UC12 on real MySQL (D104, issue #142): reviews opened by registration and by the forest check, one open review per
 * plot, the three decisions with their Idempotency-Key, the mail command written once per REQUEST_EVIDENCE, and the
 * responses checked against the frozen contract.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, ProvinceBoundaryRepositoryImpl.class, ForestBaselineRepositoryImpl.class,
        PlotReviewRepositoryImpl.class, PlotFileRepositoryImpl.class, PlotRegistryMapperImpl.class, ClockConfig.class,
        PlotReviewConfig.class,
        SpringTransactionRunner.class, PlotRegistrar.class, PlotReviewRaiser.class, PlotReviewViews.class,
        CheckPlotForestBaselineUseCaseImpl.class, ListPlotReviewsUseCaseImpl.class, GetPlotReviewUseCaseImpl.class,
        DecidePlotReviewUseCaseImpl.class, OutboxPlotEvidenceRequestPublisher.class,
        PlotReviewIntegrationTest.Json.class})
@TestPropertySource(properties = {
        "plot.forest-baseline.dataset-version=" + PlotReviewIntegrationTest.FOREST,
        "plot.review.min-overlap-percent=10"})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class PlotReviewIntegrationTest {

    static final String FOREST = "demo-forest-v1";
    private static final String SELLER = UUID.randomUUID().toString();
    private static final String OTHER_SELLER = UUID.randomUUID().toString();
    private static final String OPERATOR = UUID.randomUUID().toString();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @TestConfiguration
    static class Json {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        }
    }

    @MockBean private UserContactPort userContactPort;
    @Autowired private PlotRegistrar registrar;
    @Autowired private PlotReviewRaiser raiser;
    @Autowired private CheckPlotForestBaselineUseCaseImpl forestCheck;
    @Autowired private ListPlotReviewsUseCase listReviews;
    @Autowired private GetPlotReviewUseCase getReview;
    @Autowired private DecidePlotReviewUseCase decide;
    @Autowired private PlotReviewRepository reviews;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TransactionRunner transactionRunner;
    @Autowired private ObjectMapper objectMapper;

    private static String squareWkt(double lng, double lat, double side) {
        return String.format(Locale.ROOT, "POLYGON((%f %f, %f %f, %f %f, %f %f, %f %f))", lng, lat, lng + side, lat,
                lng + side, lat + side, lng, lat + side, lng, lat);
    }

    private static PlotGeometry square(double lng, double lat, double side) {
        return PlotGeometries.polygon(List.of(new double[]{lng, lat}, new double[]{lng + side, lat},
                new double[]{lng + side, lat + side}, new double[]{lng, lat + side}, new double[]{lng, lat}), List.of());
    }

    // a committed registration followed by its overlap check, as registerPlot does
    private String register(String seller, String label, PlotGeometry geometry) {
        PlotRegistryEntry entry = transactionRunner.inTransaction(() -> registrar.create(seller, label, geometry,
                PlotSource.KML_IMPORT, null, Province.DAK_LAK));
        registrar.checkOverlaps(entry);
        return entry.getRegistryEntryId().value();
    }

    private PlotReviewDetail onlyOpenReview() {
        PlotReviewPage page = listReviews.execute(EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE),
                PageQuery.of(0, 20));
        assertThat(page.content()).hasSize(1);
        return getReview.execute(page.content().get(0).reviewId());
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private List<Map<String, Object>> mailCommands() {
        return jdbcTemplate.queryForList("SELECT event_type, CAST(payload AS CHAR) AS payload "
                + "FROM product_domain_events WHERE event_type = 'notification.plot_evidence_requested'");
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM forest_baseline_area");
        jdbcTemplate.update("DELETE FROM forest_baseline_coverage");
        when(userContactPort.getEmail(SELLER)).thenReturn("seller@example.com");
    }

    @Test
    void overlapOnRegistration_opensOneReview_andMatchesTheFrozenDetail() throws Exception {
        String theirs = register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        String mine = register(SELLER, "Ho A", square(108.005, 12.60, 0.01));   // half of it

        PlotReviewDetail review = onlyOpenReview();

        assertThat(review.registryEntryId()).isEqualTo(mine);
        assertThat(review.sellerId()).isEqualTo(SELLER);
        assertThat(review.reasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(review.overlapPercent()).isEqualByComparingTo("50.00");
        assertThat(review.overlappingPlots()).singleElement().satisfies(o -> {
            assertThat(o.registryEntryId()).isEqualTo(theirs);
            assertThat(o.sellerId()).isEqualTo(OTHER_SELLER);
        });
        JsonNode json = objectMapper.valueToTree(review);
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlotReviewDetail", json);
        assertThat(json.path("plot").path("geometry").path("type").asText()).isEqualTo("Polygon");
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlotReviewPage", objectMapper.valueToTree(
                listReviews.execute(EnumSet.of(PlotReviewStatus.OPEN), PageQuery.of(0, 20))));
    }

    @Test
    void identicalShape_isADuplicate_andTheSameSellersPlotsAreNotReviewed() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        register(OTHER_SELLER, "Ho C", square(108.00, 12.60, 0.01));   // same seller: ignored
        register(SELLER, "Ho A", square(108.00, 12.60, 0.01));

        PlotReviewDetail review = onlyOpenReview();
        assertThat(review.reasons()).containsExactly(PlotReviewReason.DUPLICATE);
        assertThat(review.overlappingPlots()).hasSize(2);
    }

    @Test
    void forestRisk_addsToTheOpenReview_insteadOfOpeningAnother() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        jdbcTemplate.update("INSERT INTO forest_baseline_coverage (dataset_version, coverage_id, extent) "
                + "VALUES (?, 'all', ST_GeomFromText(?, 4326, 'axis-order=long-lat'))", FOREST,
                squareWkt(107.9, 12.5, 0.4));
        jdbcTemplate.update("INSERT INTO forest_baseline_area (dataset_version, baseline_area_id, forest_class, geom) "
                + "VALUES (?, 'nf-1', ?, ST_GeomFromText(?, 4326, 'axis-order=long-lat'))", FOREST,
                ForestClass.NATURAL_FOREST.name(), squareWkt(108.0, 12.6, 0.02));

        forestCheck.checkPending(50);

        assertThat(count("plot_review")).isEqualTo(2);   // the other seller's plot is HIGH_RISK too
        PlotReviewPage open = listReviews.execute(EnumSet.of(PlotReviewStatus.OPEN), PageQuery.of(0, 20));
        assertThat(open.content()).extracting(i -> i.sellerId()).containsExactlyInAnyOrder(SELLER, OTHER_SELLER);
        assertThat(open.content()).filteredOn(i -> i.sellerId().equals(SELLER)).singleElement()
                .satisfies(i -> assertThat(i.reasons())
                        .containsExactly(PlotReviewReason.OVERLAP, PlotReviewReason.FOREST_RISK));
    }

    @Test
    void requestEvidence_writesOneMailCommand_aReplayWritesNone_andEvidenceReopens() throws Exception {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        String mine = register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        String reviewId = onlyOpenReview().reviewId();
        DecidePlotReviewRequest request =
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract");

        PlotReviewDetail decided = decide.execute(reviewId, OPERATOR, "key-1", request);
        PlotReviewDetail replayed = decide.execute(reviewId, OPERATOR, "key-1", request);

        assertThat(decided.status()).isEqualTo(PlotReviewStatus.NEEDS_EVIDENCE);
        assertThat(replayed.history()).hasSize(1);
        assertThat(count("plot_review_decision")).isEqualTo(1);
        assertThat(mailCommands()).singleElement().satisfies(row -> {
            JsonNode command = objectMapper.readTree((String) row.get("payload"));
            FrozenSchemas.assertNotificationCommand("plotEvidenceRequested", command);
            assertThat(command.path("payload").path("recipientEmail").asText()).isEqualTo("seller@example.com");
            assertThat(command.path("payload").path("registryEntryId").asText()).isEqualTo(mine);
            assertThat(command.path("payload").path("operatorNote").asText()).isEqualTo("Please upload the extract");
        });

        assertThat(raiser.evidenceSubmitted(new RegistryEntryId(mine))).isTrue();
        assertThat(getReview.execute(reviewId).status()).isEqualTo(PlotReviewStatus.OPEN);
    }

    @Test
    void acceptAndConfirmRisk_closeTheReview_andAClosedReviewIs409() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        register(OTHER_SELLER, "Ho D", square(108.10, 12.60, 0.01));
        register(SELLER, "Ho E", square(108.10, 12.60, 0.01));
        PlotReviewPage page = listReviews.execute(EnumSet.of(PlotReviewStatus.OPEN), PageQuery.of(0, 20));
        String first = page.content().get(0).reviewId();
        String second = page.content().get(1).reviewId();

        assertThat(decide.execute(first, OPERATOR, "k-accept",
                new DecidePlotReviewRequest(PlotReviewDecisionType.ACCEPT, "Shared garden")).status())
                .isEqualTo(PlotReviewStatus.ACCEPTED);
        assertThat(decide.execute(second, OPERATOR, "k-confirm",
                new DecidePlotReviewRequest(PlotReviewDecisionType.CONFIRM_RISK, "Same land twice")).status())
                .isEqualTo(PlotReviewStatus.RISK_CONFIRMED);

        assertThatThrownBy(() -> decide.execute(first, OPERATOR, "k-again",
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "more")))
                .isInstanceOf(PlotReviewClosedException.class);
        // the replay of the decision that closed it is still answered
        assertThat(decide.execute(first, OPERATOR, "k-accept",
                new DecidePlotReviewRequest(PlotReviewDecisionType.ACCEPT, "Shared garden")).status())
                .isEqualTo(PlotReviewStatus.ACCEPTED);
        assertThat(mailCommands()).isEmpty();
        assertThat(listReviews.execute(EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE),
                PageQuery.of(0, 20)).totalElements()).isZero();
        // a closed review does not stop a new one: the next finding on that plot opens it
        assertThat(count("plot_review")).isEqualTo(2);
    }

    @Test
    void requestEvidence_sellerEmailNotVerified_isUnavailableToTheOperator_andChangesNothing() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        String reviewId = onlyOpenReview().reviewId();
        when(userContactPort.getEmail(SELLER)).thenThrow(new EmailNotVerifiedException());

        assertThatThrownBy(() -> decide.execute(reviewId, OPERATOR, "key-1",
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract")))
                .isInstanceOf(UserServiceUnavailableException.class);

        assertThat(count("plot_review_decision")).isZero();
        assertThat(mailCommands()).isEmpty();
    }

    @Test
    void requestEvidence_sellerWithoutProfile_isUnavailableToTheOperator_andChangesNothing() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        String reviewId = onlyOpenReview().reviewId();
        when(userContactPort.getEmail(SELLER)).thenThrow(new UserProfileNotFoundException(SELLER));

        assertThatThrownBy(() -> decide.execute(reviewId, OPERATOR, "key-1",
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract")))
                .isInstanceOf(UserServiceUnavailableException.class);

        assertThat(count("plot_review_decision")).isZero();
        assertThat(mailCommands()).isEmpty();
    }

    @Test
    void keyReusedWithAnotherBody_is409_andChangesNothing() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        String reviewId = onlyOpenReview().reviewId();
        decide.execute(reviewId, OPERATOR, "key-1",
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "first"));

        assertThatThrownBy(() -> decide.execute(reviewId, OPERATOR, "key-1",
                new DecidePlotReviewRequest(PlotReviewDecisionType.ACCEPT, "second")))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        assertThat(getReview.execute(reviewId).status()).isEqualTo(PlotReviewStatus.NEEDS_EVIDENCE);
        assertThat(count("plot_review_decision")).isEqualTo(1);
    }

    @Test
    void secondOpenReviewOfAPlot_isRefusedByTheDatabase() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        String mine = register(SELLER, "Ho A", square(108.005, 12.60, 0.01));

        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO plot_review (review_id, registry_entry_id, status, "
                + "geometry_hash, opened_at) VALUES (?, ?, 'OPEN', ?, UTC_TIMESTAMP(6))", UUID.randomUUID().toString(),
                mine, "a".repeat(64)))
                .hasMessageContaining("uk_plot_review_open_entry");
        assertThat(new BigDecimal(count("plot_review"))).isEqualByComparingTo("1");
    }

    @Test
    void latestReview_isTheOpenOne_elseTheLastClosed() {
        register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        String mine = register(SELLER, "Ho A", square(108.005, 12.60, 0.01));
        RegistryEntryId plot = new RegistryEntryId(mine);
        PlotOnShape current = new PlotOnShape(plot, PlotShape.of(square(108.005, 12.60, 0.01)));
        String first = onlyOpenReview().reviewId();
        decide.execute(first, OPERATOR, "k-1", new DecidePlotReviewRequest(PlotReviewDecisionType.ACCEPT, "ok"));

        assertThat(reviews.findLatestOn(List.of(current)).get(current).getStatus())
                .isEqualTo(PlotReviewStatus.ACCEPTED);

        raiser.raise(plot, current.shape(), PlotReviewFindings.forestRisk());

        assertThat(reviews.findLatestOn(List.of(current)).get(current).getStatus()).isEqualTo(PlotReviewStatus.OPEN);
        assertThat(count("plot_review")).isEqualTo(2);
    }

    // D107: coordinates outside the declared province open a PROVINCE_MISMATCH review, and its evidence mail says so
    @Test
    void provinceMismatch_opensAReview_andTheEvidenceMailCarriesTheReason() throws Exception {
        jdbcTemplate.update("DELETE FROM province_boundary");
        jdbcTemplate.update("INSERT INTO province_boundary (dataset_version, province, geom) VALUES "
                + "('free-gis-data-34-2025-07', 'DAK_LAK', ST_GeomFromText(?, 4326, 'axis-order=long-lat'))",
                squareWkt(107.9, 12.5, 0.4));
        PlotRegistryEntry entry = transactionRunner.inTransaction(() -> registrar.create(SELLER, "Ho A",
                square(108.10, 12.60, 0.01), PlotSource.KML_IMPORT, null, Province.LAM_DONG));
        registrar.checkNewShape(entry);
        String plot = entry.getRegistryEntryId().value();

        PlotReviewDetail review = onlyOpenReview();
        assertThat(review.registryEntryId()).isEqualTo(plot);
        assertThat(review.reasons()).containsExactly(PlotReviewReason.PROVINCE_MISMATCH);
        decide.execute(review.reviewId(), OPERATOR, "k-province",
                new DecidePlotReviewRequest(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract"));
        assertThat(mailCommands()).singleElement().satisfies(row -> {
            JsonNode command = objectMapper.readTree((String) row.get("payload"));
            FrozenSchemas.assertNotificationCommand("plotEvidenceRequested", command);
            assertThat(command.at("/payload/reasons/0").asText()).isEqualTo("PROVINCE_MISMATCH");
        });
        jdbcTemplate.update("DELETE FROM province_boundary");
    }
}
