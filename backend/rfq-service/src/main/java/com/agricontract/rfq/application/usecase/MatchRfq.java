package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.CandidatePage;
import com.agricontract.rfq.application.dto.CandidateQuery;
import com.agricontract.rfq.application.dto.ConsentCheck;
import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.application.dto.SellerReputation;
import com.agricontract.rfq.application.dto.StoredMatch;
import com.agricontract.rfq.application.exception.DependencyUnavailableException;
import com.agricontract.rfq.application.port.ConsentPort;
import com.agricontract.rfq.application.port.IntroductionStore;
import com.agricontract.rfq.application.port.MatchCandidatePort;
import com.agricontract.rfq.application.port.MatchStore;
import com.agricontract.rfq.application.port.RfqEventPublisher;
import com.agricontract.rfq.application.port.SellerReputationPort;
import com.agricontract.rfq.application.port.TransactionRunner;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.MatchScore;
import com.agricontract.rfq.domain.matching.MatchScorer;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.repository.RfqRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Matching (design §3) and automatic introduction (§4). Remote reads run outside any transaction; each write
 * re-checks that the RFQ is still OPEN on the version that was scored, so a run overtaken by an edit or a close
 * writes nothing. A full run that fails leaves the version unmatched and {@link #rematchStale} retries it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatchRfq {

    static final int CANDIDATE_PAGE_SIZE = 200;
    /** 200 × 50 = 10 000 listings per RFQ; beyond that the run fails loudly instead of scoring a partial market. */
    static final int MAX_CANDIDATE_PAGES = 50;
    /** checkConsentInternal maxItems. */
    static final int MAX_CONSENT_CHECKS = 50;

    private final RfqRepository rfqs;
    private final MatchCandidatePort candidates;
    private final SellerReputationPort reputations;
    private final ConsentPort consents;
    private final MatchStore matches;
    private final IntroductionStore introductions;
    private final RfqEventPublisher events;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final MatchScorer scorer = new MatchScorer();

    /** Full match of the current version, then introductions. Never throws: a failure is retried by the job. */
    public void matchQuietly(UUID rfqId, String correlationId) {
        try {
            match(rfqId, correlationId);
        } catch (RuntimeException e) {
            log.warn("event=rfq_match_failed rfqId={} reason={}", rfqId, e.getClass().getSimpleName());
        }
    }

    /** The retry job: OPEN RFQs whose current version was never fully matched. */
    public void rematchStale(int limit) {
        for (UUID rfqId : matches.staleOpenRfqIds(limit)) {
            matchQuietly(rfqId, UUID.randomUUID().toString());
        }
    }

    void match(UUID rfqId, String correlationId) {
        Optional<Rfq> found = rfqs.findById(rfqId);
        if (found.isEmpty() || !found.get().isOpen()) {
            return;
        }
        Rfq rfq = found.get();
        int version = rfq.version();
        List<ListingCandidate> all = new ArrayList<>();
        for (int page = 0; ; page++) {
            if (page == MAX_CANDIDATE_PAGES) {
                throw new DependencyUnavailableException("product-service", "TOO_MANY_CANDIDATES");
            }
            CandidatePage result = candidates.find(query(rfq, List.of(), page));
            all.addAll(result.content());
            if (result.last()) {
                break;
            }
        }
        List<StoredMatch> passing = score(rfq, all);
        boolean written = transactions.inTransaction(() -> {
            Optional<Rfq> current = rfqs.lockById(rfqId);
            if (current.isEmpty() || !current.get().isOpen() || current.get().version() != version) {
                return false;
            }
            matches.replaceAll(rfqId, version, passing);
            return true;
        });
        if (written) {
            introduce(rfq, passing, correlationId);
        }
    }

    /**
     * listing.changed: re-check one listing for one OPEN RFQ. A listing no longer returned by product-service (closed,
     * sold out, suspended) leaves the results. Throws on a dependency failure so the event is retried.
     */
    public void rematchListing(UUID rfqId, UUID listingId, String correlationId) {
        Optional<Rfq> found = rfqs.findById(rfqId);
        if (found.isEmpty() || !found.get().isOpen()) {
            return;
        }
        Rfq rfq = found.get();
        int version = rfq.version();
        CandidatePage result = candidates.find(query(rfq, List.of(listingId), 0));
        List<ListingCandidate> returned = result.content().stream()
                .filter(candidate -> candidate.listingId().equals(listingId)).toList();
        List<StoredMatch> passing = score(rfq, returned);
        boolean written = transactions.inTransaction(() -> {
            Optional<Rfq> current = rfqs.lockById(rfqId);
            if (current.isEmpty() || !current.get().isOpen() || current.get().version() != version) {
                return false;
            }
            if (matches.matchedVersion(rfqId) < version) {
                // The full match of this version has not finished; it reads the listing as it is now anyway.
                return false;
            }
            matches.replaceListings(rfqId, version, List.of(listingId), passing);
            return true;
        });
        if (written) {
            introduce(rfq, passing, correlationId);
        }
    }

    /** Hard filter 4 (seller lock) and the §3.2 score; only listings scoring at least 75 are kept. */
    private List<StoredMatch> score(Rfq rfq, List<ListingCandidate> listings) {
        if (listings.isEmpty()) {
            return List.of();
        }
        Set<UUID> sellers = listings.stream().map(ListingCandidate::sellerOrganizationId)
                .collect(Collectors.toCollection(HashSet::new));
        Map<UUID, SellerReputation> reputation = reputations.lookup(sellers);
        List<StoredMatch> passing = new ArrayList<>();
        for (ListingCandidate listing : listings) {
            SellerReputation seller = reputation.get(listing.sellerOrganizationId());
            if (seller == null) {
                throw new DependencyUnavailableException("reputation-service", "MISSING_ITEMS");
            }
            if (seller.locked()) {
                continue;
            }
            MatchScore score = scorer.score(rfq.terms(), listing);
            if (score.passes()) {
                passing.add(new StoredMatch(listing, score, seller));
            }
        }
        passing.sort(Comparator.comparing((StoredMatch m) -> m.score().total()).reversed());
        return passing;
    }

    /**
     * §4: one introduction per seller organization and RFQ, with the seller's best passing listing that has the
     * seller's consent ("cho đúng listing này": LISTING_AUTO_INTRODUCTION is per listing). Consent is asked for every
     * passing listing of a seller not yet introduced, right before writing and fail-closed: a refused buyer consent or
     * a short answer writes nothing. The write re-checks OPEN and the scored version, and the UNIQUE key keeps two
     * concurrent runs from introducing the same seller twice.
     */
    private void introduce(Rfq rfq, List<StoredMatch> passing, String correlationId) {
        Set<UUID> already = transactions.inTransaction(() -> introductions.introducedSellers(rfq.rfqId()));
        List<StoredMatch> queue = passing.stream()
                .filter(match -> !already.contains(match.listing().sellerOrganizationId())).toList();
        List<StoredMatch> consented = new ArrayList<>();
        for (int from = 0; from < queue.size(); from += MAX_CONSENT_CHECKS - 1) {
            List<StoredMatch> chunk = queue.subList(from, Math.min(queue.size(), from + MAX_CONSENT_CHECKS - 1));
            List<ConsentCheck> checks = new ArrayList<>();
            checks.add(ConsentCheck.buyer(rfq.rfqId()));
            chunk.forEach(match -> checks.add(ConsentCheck.seller(match.listing().listingId())));
            List<Boolean> granted = consents.granted(checks);
            if (granted.size() != checks.size() || !granted.getFirst()) {
                return;
            }
            for (int i = 0; i < chunk.size(); i++) {
                if (granted.get(i + 1)) {
                    consented.add(chunk.get(i));
                }
            }
        }
        // passing is sorted by score, highest first, so the first consented listing of a seller is its best one
        Map<UUID, StoredMatch> bestPerSeller = new LinkedHashMap<>();
        consented.forEach(match -> bestPerSeller.putIfAbsent(match.listing().sellerOrganizationId(), match));
        bestPerSeller.values().forEach(match -> write(rfq, match, correlationId));
    }

    private void write(Rfq scored, StoredMatch match, String correlationId) {
        transactions.run(() -> {
            Optional<Rfq> current = rfqs.lockById(scored.rfqId());
            if (current.isEmpty() || !current.get().isOpen() || current.get().version() != scored.version()) {
                return;
            }
            Introduction introduction = new Introduction(UUID.randomUUID(), scored.rfqId(), scored.version(),
                    scored.buyerOrganizationId(), match.listing().sellerOrganizationId(), match.listing().listingId(),
                    match.score().exact(), clock.instant());
            if (introductions.tryInsert(introduction)) {
                events.listingIntroduced(introduction, correlationId);
            }
        });
    }

    private static CandidateQuery query(Rfq rfq, List<UUID> listingIds, int page) {
        return new CandidateQuery(rfq.terms().coffeeType().name(), rfq.terms().quantityKg(),
                rfq.terms().requireEudrPass(), listingIds, page, CANDIDATE_PAGE_SIZE);
    }
}
