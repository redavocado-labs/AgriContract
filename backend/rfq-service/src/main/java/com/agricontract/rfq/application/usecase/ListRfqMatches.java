package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.Actor;
import com.agricontract.rfq.application.dto.MatchView;
import com.agricontract.rfq.application.dto.Membership;
import com.agricontract.rfq.application.dto.PageView;
import com.agricontract.rfq.application.dto.StoredMatch;
import com.agricontract.rfq.application.exception.RfqNotFoundException;
import com.agricontract.rfq.application.port.IntroductionStore;
import com.agricontract.rfq.application.port.MatchStore;
import com.agricontract.rfq.application.port.TransactionRunner;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.MatchScore;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqStatus;
import com.agricontract.rfq.domain.repository.RfqRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * listRfqMatches: listings scoring at least 75 on the current version, highest first, with the breakdown. A CLOSED
 * RFQ keeps showing its last results (the buyer may still send offers from them); a DRAFT has none.
 */
@Service
@RequiredArgsConstructor
public class ListRfqMatches {

    private final RfqRepository rfqs;
    private final RfqAccess access;
    private final MatchStore matches;
    private final IntroductionStore introductions;
    private final TransactionRunner transactions;

    public PageView<MatchView> list(Actor actor, UUID rfqId, int page, int size) {
        Membership member = access.reader(actor);
        record Read(Rfq rfq, List<StoredMatch> rows, long total, Map<UUID, UUID> introduced) {
        }
        Read read = transactions.inTransaction(() -> {
            Rfq rfq = rfqs.findById(rfqId).orElseThrow(RfqNotFoundException::new);
            if (rfq.status() == RfqStatus.DRAFT) {
                return new Read(rfq, List.of(), 0, Map.of());
            }
            return new Read(rfq, matches.page(rfqId, rfq.version(), page, size), matches.count(rfqId, rfq.version()),
                    introductions.introducedListings(rfqId));
        });
        access.requireOwner(read.rfq(), member);
        List<MatchView> views = read.rows().stream()
                .map(row -> view(row, read.rfq(), read.introduced().containsKey(row.listing().listingId()))).toList();
        return PageView.of(views, page, size, read.total());
    }

    private static MatchView view(StoredMatch match, Rfq rfq, boolean introduced) {
        ListingCandidate l = match.listing();
        MatchScore score = match.score();
        var listing = new MatchView.Listing(l.productName(), rfq.terms().coffeeType().name(), l.coverImageUrl(),
                l.askingUnitPrice().setScale(2).toPlainString(), l.quantityAvailable(), l.minOrderQuantity(),
                l.estimatedAvailabilityDate(), l.plotProvinceCodes(), l.eudrStatus());
        var criteria = score.criteria().stream().map(c -> new MatchView.Criterion(c.criterion().name(),
                c.criterion().maxPoints(), c.points(), c.detail())).toList();
        var reputation = match.reputation() == null ? null
                : new MatchView.Reputation(match.reputation().score(), match.reputation().locked());
        return new MatchView(l.listingId(), l.listingVersionToken(), l.sellerOrganizationId(), null, listing,
                reputation, score.exact(), score.displayScore(), criteria, rfq.version(), introduced, null);
    }
}
