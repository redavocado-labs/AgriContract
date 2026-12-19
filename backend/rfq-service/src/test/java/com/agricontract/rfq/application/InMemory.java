package com.agricontract.rfq.application;

import com.agricontract.rfq.application.dto.CandidatePage;
import com.agricontract.rfq.application.dto.CandidateQuery;
import com.agricontract.rfq.application.dto.ConsentCheck;
import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.application.dto.SellerReputation;
import com.agricontract.rfq.application.dto.StoredMatch;
import com.agricontract.rfq.application.port.ConsentPort;
import com.agricontract.rfq.application.port.IntroductionStore;
import com.agricontract.rfq.application.port.MatchCandidatePort;
import com.agricontract.rfq.application.port.MatchStore;
import com.agricontract.rfq.application.port.RfqEventPublisher;
import com.agricontract.rfq.application.port.SellerReputationPort;
import com.agricontract.rfq.application.port.TransactionRunner;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqStatus;
import com.agricontract.rfq.domain.repository.RfqRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** In-memory adapters for use case tests. */
final class InMemory {

    private InMemory() {
    }

    static final class Rfqs implements RfqRepository {
        final Map<UUID, Rfq> rows = new HashMap<>();
        /** Runs when lockById is called, to simulate a concurrent edit or close. */
        Runnable onLock = () -> { };

        public Optional<Rfq> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        public Optional<Rfq> lockById(UUID id) { onLock.run(); return findById(id); }
        public void insert(Rfq rfq) { rows.put(rfq.rfqId(), rfq); }
        public void update(Rfq rfq, boolean newVersion) { rows.put(rfq.rfqId(), rfq); }
        public void delete(UUID id) { rows.remove(id); }
        public void lockOrganization(UUID org) { }
        public int countOpen(UUID org) {
            return (int) rows.values().stream().filter(r -> r.buyerOrganizationId().equals(org) && r.isOpen()).count();
        }
        public List<Rfq> findByOrganization(UUID org, RfqStatus s, int page, int size) { return List.of(); }
        public long countByOrganization(UUID org, RfqStatus s) { return 0; }
        public List<UUID> findOpenIds(CoffeeType type) {
            return rows.values().stream().filter(r -> r.isOpen() && r.terms().coffeeType() == type)
                    .map(Rfq::rfqId).toList();
        }
        public List<UUID> findExpiredOpenIds(Instant now, int limit) { return List.of(); }
    }

    static final class Candidates implements MatchCandidatePort {
        final List<ListingCandidate> market = new ArrayList<>();
        int calls;

        public CandidatePage find(CandidateQuery query) {
            calls++;
            List<ListingCandidate> content = query.listingIds().isEmpty() ? market
                    : market.stream().filter(l -> query.listingIds().contains(l.listingId())).toList();
            return new CandidatePage(content, true);
        }
    }

    static final class Reputations implements SellerReputationPort {
        final Set<UUID> locked = new HashSet<>();

        public Map<UUID, SellerReputation> lookup(Set<UUID> sellers) {
            Map<UUID, SellerReputation> answer = new HashMap<>();
            sellers.forEach(s -> answer.put(s, new SellerReputation(90, locked.contains(s))));
            return answer;
        }
    }

    /** Grants what is in {@link #granted}; scope ids are RFQ or listing ids. */
    static final class Consents implements ConsentPort {
        final Set<String> granted = new HashSet<>();
        final List<List<ConsentCheck>> asked = new ArrayList<>();

        public List<Boolean> granted(List<ConsentCheck> checks) {
            asked.add(checks);
            return checks.stream().map(c -> granted.contains(c.code() + ":" + c.scopeId())).toList();
        }

        void grantBuyer(UUID rfqId) { granted.add("RFQ_AUTO_INTRODUCTION:" + rfqId); }
        void grantSeller(UUID listingId) { granted.add("LISTING_AUTO_INTRODUCTION:" + listingId); }
    }

    static final class Matches implements MatchStore {
        final Map<String, StoredMatch> rows = new HashMap<>();
        final Map<UUID, Integer> matched = new HashMap<>();

        public void replaceAll(UUID rfqId, int v, List<StoredMatch> matches) {
            rows.keySet().removeIf(k -> k.startsWith(rfqId + "/" + v + "/"));
            matches.forEach(m -> rows.put(rfqId + "/" + v + "/" + m.listing().listingId(), m));
            matched.merge(rfqId, v, Math::max);
        }
        public void replaceListings(UUID rfqId, int v, Collection<UUID> ids, List<StoredMatch> passing) {
            ids.forEach(id -> rows.remove(rfqId + "/" + v + "/" + id));
            passing.forEach(m -> rows.put(rfqId + "/" + v + "/" + m.listing().listingId(), m));
        }
        public int matchedVersion(UUID rfqId) { return matched.getOrDefault(rfqId, 0); }
        public List<StoredMatch> page(UUID rfqId, int v, int page, int size) { return all(rfqId, v); }
        public List<StoredMatch> all(UUID rfqId, int v) {
            return rows.entrySet().stream().filter(e -> e.getKey().startsWith(rfqId + "/" + v + "/"))
                    .map(Map.Entry::getValue).toList();
        }
        public long count(UUID rfqId, int v) { return all(rfqId, v).size(); }
        public List<UUID> staleOpenRfqIds(int limit) { return List.of(); }
    }

    static final class Introductions implements IntroductionStore {
        final List<Introduction> rows = new ArrayList<>();

        public boolean tryInsert(Introduction i) {
            if (rows.stream().anyMatch(r -> r.rfqId().equals(i.rfqId())
                    && r.sellerOrganizationId().equals(i.sellerOrganizationId()))) {
                return false;
            }
            return rows.add(i);
        }
        public Set<UUID> introducedSellers(UUID rfqId) {
            Set<UUID> sellers = new HashSet<>();
            rows.stream().filter(r -> r.rfqId().equals(rfqId)).forEach(r -> sellers.add(r.sellerOrganizationId()));
            return sellers;
        }
        public Map<UUID, UUID> introducedListings(UUID rfqId) {
            Map<UUID, UUID> listings = new HashMap<>();
            rows.stream().filter(r -> r.rfqId().equals(rfqId)).forEach(r -> listings.put(r.listingId(), r.introductionId()));
            return listings;
        }
    }

    static final class Events implements RfqEventPublisher {
        final List<String> published = new ArrayList<>();

        public void listingIntroduced(Introduction i, String c) { published.add("rfq.listing_introduced:" + i.listingId()); }
        public void updated(Rfq rfq, String c) { published.add("rfq.updated:" + rfq.version()); }
        public void closed(Rfq rfq, String c) { published.add("rfq.closed"); }
    }

    static final class Transactions implements TransactionRunner {
        public <T> T inTransaction(Supplier<T> work) { return work.get(); }
    }
}
