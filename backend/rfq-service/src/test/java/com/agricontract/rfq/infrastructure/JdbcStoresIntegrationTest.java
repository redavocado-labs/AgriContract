package com.agricontract.rfq.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.rfq.application.dto.ContractTotals;
import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.application.dto.SellerReputation;
import com.agricontract.rfq.application.dto.StoredMatch;
import com.agricontract.rfq.application.port.ContractLinkStore.Stage;
import com.agricontract.rfq.application.port.IdempotencyStore.Outcome;
import com.agricontract.rfq.domain.Fixtures;
import com.agricontract.rfq.domain.matching.MatchScorer;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.infrastructure.persistence.JdbcContractLinkStore;
import com.agricontract.rfq.infrastructure.persistence.JdbcIdempotencyStore;
import com.agricontract.rfq.infrastructure.persistence.JdbcIntroductionStore;
import com.agricontract.rfq.infrastructure.persistence.JdbcMatchStore;
import com.agricontract.rfq.infrastructure.persistence.JdbcRfqRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The SQL behind the rules: Flyway V1/V2, versions, UNIQUE introduction, contract events in any order, keys. */
@Testcontainers(disabledWithoutDocker = true)
class JdbcStoresIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    private static final Instant NOW = Instant.parse("2026-12-19T08:00:00Z");
    private static JdbcTemplate jdbc;
    private static TransactionTemplate tx;

    @BeforeAll
    static void migrate() {
        String url = MYSQL.getJdbcUrl() + "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true";
        Flyway.configure().dataSource(url, MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        var dataSource = new DriverManagerDataSource(url, MYSQL.getUsername(), MYSQL.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    private static Rfq stored() {
        Rfq rfq = Rfq.draft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Fixtures.terms(List.of("66")),
                null, null, NOW);
        rfq.publish(NOW);
        new JdbcRfqRepository(jdbc).insert(rfq);
        return rfq;
    }

    @Test
    void rfqRoundTripsAndKeepsEveryVersion() {
        JdbcRfqRepository repository = new JdbcRfqRepository(jdbc);
        Rfq rfq = stored();
        rfq.edit(Fixtures.terms(), null, NOW.plusSeconds(60));
        repository.update(rfq, true);
        Rfq read = repository.findById(rfq.rfqId()).orElseThrow();
        assertThat(read.version()).isEqualTo(2);
        assertThat(read.terms()).isEqualTo(rfq.terms());
        assertThat(read.expiresAt()).isEqualTo(rfq.expiresAt().truncatedTo(ChronoUnit.MICROS));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rfq_version WHERE rfq_id = ?", Integer.class,
                rfq.rfqId().toString())).isEqualTo(2);
        assertThat(repository.countOpen(rfq.buyerOrganizationId())).isEqualTo(1);
    }

    @Test
    void matchesRoundTripHighestFirstAndMarkTheVersionMatched() {
        Rfq rfq = stored();
        JdbcMatchStore store = new JdbcMatchStore(jdbc, Clock.fixed(NOW, ZoneOffset.UTC));
        var perfect = Fixtures.perfect();
        var late = Fixtures.listing(UUID.randomUUID(), UUID.randomUUID(), perfect.qualitySpec(), "50000.00",
                "10000", Fixtures.NEED_BY.plusDays(7));
        MatchScorer scorer = new MatchScorer();
        store.replaceAll(rfq.rfqId(), 1, List.of(
                new StoredMatch(late, scorer.score(rfq.terms(), late), new SellerReputation(null, false)),
                new StoredMatch(perfect, scorer.score(rfq.terms(), perfect), new SellerReputation(80, false))));
        List<StoredMatch> page = store.page(rfq.rfqId(), 1, 0, 20);
        assertThat(page).extracting(m -> m.listing().listingId()).containsExactly(perfect.listingId(), late.listingId());
        assertThat(page.getFirst().score().exact()).isEqualTo("100.0");
        assertThat(page.get(1).reputation().score()).isNull();
        assertThat(store.matchedVersion(rfq.rfqId())).isEqualTo(1);
        store.replaceListings(rfq.rfqId(), 1, List.of(late.listingId()), List.of());
        assertThat(store.count(rfq.rfqId(), 1)).isEqualTo(1);
    }

    @Test
    void twoConcurrentIntroductionsOfOneSellerWriteOnce() throws Exception {
        Rfq rfq = stored();
        UUID seller = UUID.randomUUID();
        JdbcIntroductionStore store = new JdbcIntroductionStore(jdbc);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> introduce = () -> {
            start.await();
            return tx.execute(s -> store.tryInsert(new Introduction(UUID.randomUUID(), rfq.rfqId(), 1,
                    rfq.buyerOrganizationId(), seller, UUID.randomUUID(), "90.0", NOW)));
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(introduce);
            var second = pool.submit(introduce);
            start.countDown();
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(store.introducedSellers(rfq.rfqId())).containsExactly(seller);
    }

    @Test
    void contractEventsInAnyOrderNeverGoBack() {
        Rfq rfq = stored();
        JdbcContractLinkStore links = new JdbcContractLinkStore(jdbc);
        UUID signedFirst = UUID.randomUUID();
        links.apply(signedFirst, null, new BigDecimal("3000"), Stage.SIGNED);
        links.apply(signedFirst, rfq.rfqId(), new BigDecimal("3000"), Stage.OFFERED);
        UUID offered = UUID.randomUUID();
        links.apply(offered, rfq.rfqId(), new BigDecimal("2000"), Stage.OFFERED);
        ContractTotals totals = links.totals(rfq.rfqId());
        assertThat(totals.signedQuantityKg()).isEqualByComparingTo("3000");
        assertThat(totals.offeredQuantityKg()).isEqualByComparingTo("2000");
        links.apply(offered, null, null, Stage.ENDED);
        links.apply(offered, null, new BigDecimal("2000"), Stage.SIGNED);
        assertThat(links.totals(rfq.rfqId()).offeredQuantityKg()).isEqualByComparingTo("0");
        assertThat(links.totals(rfq.rfqId()).signedQuantityKg()).isEqualByComparingTo("3000");
    }

    @Test
    void idempotencyKeyIsFirstThenReplayThenConflict() {
        JdbcIdempotencyStore store = new JdbcIdempotencyStore(jdbc);
        UUID actor = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        String hash = "a".repeat(64);
        assertThat(store.claim(actor, "CREATE_RFQ", key, hash)).isEqualTo(Outcome.FIRST);
        store.recordResult(actor, "CREATE_RFQ", key, "ref");
        assertThat(store.claim(actor, "CREATE_RFQ", key, hash)).isEqualTo(Outcome.REPLAY);
        assertThat(store.resultOf(actor, "CREATE_RFQ", key)).contains("ref");
        assertThat(store.claim(actor, "CREATE_RFQ", key, "b".repeat(64))).isEqualTo(Outcome.CONFLICT);
    }
}
