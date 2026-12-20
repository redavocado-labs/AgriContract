package com.agricontract.rfq.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.rfq.application.usecase.MatchRfq;
import com.agricontract.rfq.domain.Fixtures;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.QualitySpec;
import com.agricontract.rfq.domain.model.Rfq;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Matching and automatic introduction (design §3, §4) against in-memory ports. */
class MatchRfqTest {

    private static final Instant NOW = Instant.parse("2026-12-19T08:00:00Z");

    private final InMemory.Rfqs rfqs = new InMemory.Rfqs();
    private final InMemory.Candidates candidates = new InMemory.Candidates();
    private final InMemory.Reputations reputations = new InMemory.Reputations();
    private final InMemory.Consents consents = new InMemory.Consents();
    private final InMemory.Matches matches = new InMemory.Matches();
    private final InMemory.Introductions introductions = new InMemory.Introductions();
    private final InMemory.Events events = new InMemory.Events();
    private MatchRfq matcher;
    private Rfq rfq;

    @BeforeEach
    void setUp() {
        matcher = new MatchRfq(rfqs, candidates, reputations, consents, matches, introductions, events,
                new InMemory.Transactions(), Clock.fixed(NOW, ZoneOffset.UTC));
        rfq = Rfq.draft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Fixtures.terms(), null, null, NOW);
        rfq.publish(NOW);
        rfqs.insert(rfq);
        consents.grantBuyer(rfq.rfqId());
    }

    private ListingCandidate listedAndConsented(UUID seller) {
        ListingCandidate listing = Fixtures.listing(UUID.randomUUID(), seller, new QualitySpec(
                new BigDecimal("12.5"), new BigDecimal("1"), new BigDecimal("5")), "50000.00", "10000",
                Fixtures.NEED_BY);
        candidates.market.add(listing);
        consents.grantSeller(listing.listingId());
        return listing;
    }

    @Test
    void bothConsentsGivenIntroducesOnce() {
        ListingCandidate listing = listedAndConsented(UUID.randomUUID());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isEqualTo(1);
        assertThat(introductions.rows).singleElement()
                .satisfies(i -> assertThat(i.listingId()).isEqualTo(listing.listingId()));
        assertThat(events.published).containsExactly("rfq.listing_introduced:" + listing.listingId());
    }

    @Test
    void lockedSellerIsDroppedEvenWithAPerfectScore() {
        UUID seller = UUID.randomUUID();
        listedAndConsented(seller);
        reputations.locked.add(seller);
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isZero();
        assertThat(introductions.rows).isEmpty();
    }

    @Test
    void buyerConsentOffMatchesButIntroducesNobody() {
        consents.granted.clear();
        listedAndConsented(UUID.randomUUID());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isEqualTo(1);
        assertThat(introductions.rows).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void sellerConsentWithdrawnBeforeSendingIsNotIntroduced() {
        ListingCandidate listing = listedAndConsented(UUID.randomUUID());
        consents.granted.remove("LISTING_AUTO_INTRODUCTION:" + listing.listingId());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(introductions.rows).isEmpty();
    }

    @Test
    void rfqClosedBetweenScoringAndSendingIntroducesNobody() {
        listedAndConsented(UUID.randomUUID());
        int[] locks = {0};
        rfqs.onLock = () -> {
            if (++locks[0] == 2) { // first lock stores the matches, the second is the introduction write
                rfq.close(NOW);
            }
        };
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(introductions.rows).isEmpty();
    }

    @Test
    void twoListingsOfOneSellerMatchingAtOnceGiveOneIntroductionOfTheBestListing() {
        UUID seller = UUID.randomUUID();
        ListingCandidate perfect = listedAndConsented(seller);
        ListingCandidate dearer = Fixtures.listing(UUID.randomUUID(), seller, new QualitySpec(new BigDecimal("12.5"),
                new BigDecimal("1"), new BigDecimal("5")), "51000.00", "10000", Fixtures.NEED_BY);
        candidates.market.add(dearer);
        consents.grantSeller(dearer.listingId());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isEqualTo(2);
        assertThat(introductions.rows).singleElement()
                .satisfies(i -> assertThat(i.listingId()).isEqualTo(perfect.listingId()));
    }

    private ListingCandidate listed(UUID seller, String price) {
        ListingCandidate listing = Fixtures.listing(UUID.randomUUID(), seller, new QualitySpec(new BigDecimal("12.5"),
                new BigDecimal("1"), new BigDecimal("5")), price, "10000", Fixtures.NEED_BY);
        candidates.market.add(listing);
        return listing;
    }

    // review on #947: listing A scores about 92 without seller consent, listing B about 82 with it
    @Test
    void sellerIsIntroducedWithTheirBestListingThatHasConsent() {
        UUID seller = UUID.randomUUID();
        listed(seller, "51200.00");
        ListingCandidate b = listed(seller, "53000.00");
        consents.grantSeller(b.listingId());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isEqualTo(2);
        assertThat(consents.asked).singleElement().satisfies(checks -> assertThat(checks).hasSize(3));
        assertThat(introductions.rows).singleElement()
                .satisfies(i -> assertThat(i.listingId()).isEqualTo(b.listingId()));
        assertThat(events.published).containsExactly("rfq.listing_introduced:" + b.listingId());
    }

    @Test
    void sellerWithNoConsentedPassingListingIsNotIntroduced() {
        UUID seller = UUID.randomUUID();
        listed(seller, "51200.00");
        listed(seller, "53000.00");
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isEqualTo(2);
        assertThat(introductions.rows).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void sameEventReplayedOrAnotherListingLaterNeverIntroducesTheSellerTwice() {
        UUID seller = UUID.randomUUID();
        listedAndConsented(seller);
        matcher.matchQuietly(rfq.rfqId(), "corr");
        ListingCandidate later = listedAndConsented(seller);
        matcher.rematchListing(rfq.rfqId(), later.listingId(), "corr");
        matcher.rematchListing(rfq.rfqId(), later.listingId(), "corr");
        assertThat(introductions.rows).hasSize(1);
        assertThat(events.published).hasSize(1);
    }

    @Test
    void listingThatNoLongerQualifiesLeavesTheResults() {
        ListingCandidate listing = listedAndConsented(UUID.randomUUID());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        candidates.market.clear(); // closed or sold out: product-service no longer returns it
        matcher.rematchListing(rfq.rfqId(), listing.listingId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isZero();
        assertThat(introductions.rows).hasSize(1); // a sent introduction is evidence and stays
    }

    @Test
    void scoreUnder75IsNeitherShownNorIntroduced() {
        ListingCandidate poor = Fixtures.listing(UUID.randomUUID(), UUID.randomUUID(), new QualitySpec(
                new BigDecimal("15"), new BigDecimal("1.2"), new BigDecimal("5")), "50000.00", "10000",
                Fixtures.NEED_BY);
        candidates.market.add(poor);
        consents.grantSeller(poor.listingId());
        matcher.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.count(rfq.rfqId(), 1)).isZero();
        assertThat(introductions.rows).isEmpty();
    }

    @Test
    void dependencyFailureLeavesTheVersionUnmatchedForTheRetryJob() {
        listedAndConsented(UUID.randomUUID());
        MatchRfq failing = new MatchRfq(rfqs, q -> { throw new IllegalStateException("down"); }, reputations,
                consents, matches, introductions, events, new InMemory.Transactions(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        failing.matchQuietly(rfq.rfqId(), "corr");
        assertThat(matches.matchedVersion(rfq.rfqId())).isZero();
        assertThat(introductions.rows).isEmpty();
    }
}
