package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.MatchCandidate;
import com.agricontract.product.application.dto.MatchCandidatePage;
import com.agricontract.product.application.dto.MatchCandidateQuery;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.CoffeeQualitySpec;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.EudrStatus;
import com.agricontract.product.domain.model.vo.ListingGoods;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** findListingMatchCandidates on real MySQL (#835, design §8d): the hard conditions, the re-check ids and paging. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListingRepositoryImpl.class, PlotRegistryRepositoryImpl.class, ListingMapperImpl.class,
        PlotRegistryMapperImpl.class, FindListingMatchCandidatesUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ListingMatchCandidatesIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final String SELLER = "seller-1";
    private static final String ORGANIZATION = "6f1c2a5e-0000-4000-8000-000000000001";
    private static final String LOW = "plot-low";
    private static final String LOW_LAM_DONG = "plot-low-ld";
    private static final String HIGH = "plot-high";
    private static final String UNCHECKED = "plot-unchecked";

    @Autowired private FindListingMatchCandidatesUseCase useCase;
    @Autowired private ListingRepository listingRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        plot(LOW, "DAK_LAK", "LOW_RISK");
        plot(LOW_LAM_DONG, "LAM_DONG", "LOW_RISK");
        plot(HIGH, "DAK_LAK", "HIGH_RISK");
        plot(UNCHECKED, "DAK_LAK", null);
    }

    private void plot(String id, String province, String riskLevel) {
        PlotFixtures.insertRegistryEntry(jdbcTemplate, id, SELLER);
        jdbcTemplate.update("UPDATE plot_registry_entry SET declared_province = ?, geo_risk_level = ?, "
                        + "geo_verification_status = ? WHERE registry_entry_id = ?",
                province, riskLevel, riskLevel == null ? "UNVERIFIED" : "CHECKED", id);
    }

    // ids sort in the order of n
    private static String id(int n) {
        return "0b3a9c1e-1111-4000-8000-%012d".formatted(n);
    }

    private String listing(int n, CoffeeType type, String... plots) {
        ListingGoods goods = GoodsFixtures.coffeeGoods();
        CoffeeQualitySpec spec = goods.declaredQualitySpec();
        Listing listing = Listing.create(new ListingId(id(n)), SELLER, new ProductId("product-1"), "Ca phe",
                "https://cdn.test/cover.jpg", new BigDecimal("50000"), new BigDecimal("1000"),
                new BigDecimal("52000.50"), Stream.of(plots).map(PlotFixtures::listingPlot).toList(),
                new ListingGoods(goods.categoryId(), goods.commodity(), goods.cropYear(), goods.harvestSeason(),
                        goods.certifications(), goods.regionText(), new CoffeeQualitySpec(type,
                        spec.moisturePercent(), spec.foreignMatterPercent(), spec.blackBrokenBeansPercent()),
                        goods.packagingDeclaration(), goods.warehouseLocation(), goods.estimatedAvailabilityDate(),
                        goods.traceabilityEvidencePackageId()));
        listing.belongsTo(new SellerOrganization(ORGANIZATION, "HTX Ea Kar"));
        listingRepository.save(listing);
        return id(n);
    }

    private void set(String listingId, String assignment) {
        assertThat(jdbcTemplate.update("UPDATE listings SET " + assignment + " WHERE listing_id = ?", listingId))
                .isEqualTo(1);
    }

    private MatchCandidatePage find(String quantity, boolean eudr, List<String> ids, Integer page, Integer size) {
        return useCase.execute(new MatchCandidateQuery(CoffeeType.ROBUSTA, new BigDecimal(quantity), eudr,
                ids == null ? null : ids.stream().map(UUID::fromString).toList(), page, size));
    }

    private static List<String> idsOf(MatchCandidatePage page) {
        return page.content().stream().map(MatchCandidate::listingId).toList();
    }

    @Test
    void aCandidate_carriesWhatRfqScores() {
        String listingId = listing(1, CoffeeType.ROBUSTA, LOW_LAM_DONG, LOW, HIGH);

        MatchCandidatePage page = find("1000", false, null, null, null);

        assertThat(page.last()).isTrue();
        assertThat(page.size()).isEqualTo(200);
        MatchCandidate found = page.content().get(0);
        assertThat(found.listingId()).isEqualTo(listingId);
        assertThat(found.listingVersionToken())
                .isEqualTo(listingRepository.findById(new ListingId(listingId)).orElseThrow().getVersionToken());
        assertThat(found.sellerOrganizationId()).isEqualTo(ORGANIZATION);
        assertThat(found.productName()).isEqualTo("Ca phe");
        assertThat(found.coverImageUrl()).isEqualTo("https://cdn.test/cover.jpg");
        assertThat(found.askingUnitPrice()).isEqualTo("52000.50");
        assertThat(found.quantityAvailable()).isEqualByComparingTo("50000");
        assertThat(found.minOrderQuantity()).isEqualByComparingTo("1000");
        assertThat(found.declaredQualitySpec().type()).isEqualTo(CoffeeType.ROBUSTA);
        assertThat(found.estimatedAvailabilityDate()).isEqualTo("2026-12-01");
        // one code per province, sorted; the worst plot decides the status
        assertThat(found.plotProvinceCodes()).containsExactly("DAK_LAK", "LAM_DONG");
        assertThat(found.eudrStatus()).isEqualTo(EudrStatus.PENDING);
    }

    @Test
    void onlyOpenListingsOfTheTypeWithStock_andAnOrganization_areCandidates() {
        String available = listing(1, CoffeeType.ROBUSTA, LOW);
        String partly = listing(2, CoffeeType.ROBUSTA, LOW);
        set(partly, "status = 'PARTIALLY_COMMITTED', quantity_available = 1");
        listing(3, CoffeeType.ARABICA, LOW);
        set(listing(4, CoffeeType.ROBUSTA, LOW), "status = 'CLOSED', close_reason = 'SELLER_CLOSED'");
        set(listing(5, CoffeeType.ROBUSTA, LOW),
                "suspended_at = UTC_TIMESTAMP(6), suspended_reason = 'x', suspended_by = 'op-1'");
        set(listing(6, CoffeeType.ROBUSTA, LOW), "quantity_available = NULL");
        set(listing(7, CoffeeType.ROBUSTA, LOW), "min_order_quantity = NULL");
        set(listing(8, CoffeeType.ROBUSTA, LOW), "seller_organization_id = NULL");

        assertThat(idsOf(find("1000", false, null, null, null))).containsExactly(available, partly);
    }

    @Test
    void theRequestedQuantity_mustReachTheMinimumOrder() {
        String listingId = listing(1, CoffeeType.ROBUSTA, LOW);

        assertThat(idsOf(find("999.999", false, null, null, null))).isEmpty();
        assertThat(idsOf(find("1000", false, null, null, null))).containsExactly(listingId);
        // more than the stock still matches: the buyer may take part of it (rfq design §3.1)
        assertThat(idsOf(find("900000", false, null, null, null))).containsExactly(listingId);
    }

    @Test
    void requireEudrPass_needsEveryPlotToPass() {
        String passes = listing(1, CoffeeType.ROBUSTA, LOW, LOW_LAM_DONG);
        String oneHigh = listing(2, CoffeeType.ROBUSTA, LOW, HIGH);
        String unchecked = listing(3, CoffeeType.ROBUSTA, UNCHECKED);
        String withoutPlots = listing(4, CoffeeType.ROBUSTA, LOW);
        jdbcTemplate.update("DELETE FROM listing_plot WHERE listing_id = ?", withoutPlots);

        MatchCandidatePage strict = find("1000", true, null, null, null);
        assertThat(idsOf(strict)).containsExactly(passes);
        assertThat(strict.content().get(0).eudrStatus()).isEqualTo(EudrStatus.PASS);

        // the filter and the status shown never disagree
        assertThat(find("1000", false, null, null, null).content())
                .extracting(MatchCandidate::listingId, MatchCandidate::eudrStatus)
                .containsExactly(
                        tuple(passes, EudrStatus.PASS),
                        tuple(oneHigh, EudrStatus.PENDING),
                        tuple(unchecked, EudrStatus.PENDING),
                        tuple(withoutPlots, EudrStatus.PENDING));
    }

    @Test
    void listingIds_reCheckOnlyThose_andTheConditionsStillApply() {
        String first = listing(1, CoffeeType.ROBUSTA, LOW);
        listing(2, CoffeeType.ROBUSTA, LOW);
        String arabica = listing(3, CoffeeType.ARABICA, LOW);

        assertThat(idsOf(find("1000", false, List.of(first, arabica, id(99)), null, null))).containsExactly(first);
        MatchCandidatePage none = find("1000", false, List.of(), null, null);
        assertThat(none.content()).isEmpty();
        assertThat(none.last()).isTrue();
    }

    @Test
    void pages_coverEveryListingOnce_andSayWhichIsTheLast() {
        List<String> all = Stream.of(3, 1, 4, 2).map(n -> listing(n, CoffeeType.ROBUSTA, LOW)).sorted().toList();

        MatchCandidatePage first = find("1000", false, null, 0, 2);
        MatchCandidatePage second = find("1000", false, null, 1, 2);
        assertThat(first.last()).isFalse();
        // exactly full, with nothing behind it
        assertThat(second.last()).isTrue();
        assertThat(Stream.of(first, second).flatMap(page -> idsOf(page).stream())).containsExactlyElementsOf(all);

        MatchCandidatePage beyond = find("1000", false, null, Integer.MAX_VALUE, 500);
        assertThat(beyond.content()).isEmpty();
        assertThat(beyond.last()).isTrue();
    }
}
