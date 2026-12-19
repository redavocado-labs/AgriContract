package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.Actor;
import com.agricontract.rfq.application.dto.ConsentCheck;
import com.agricontract.rfq.application.dto.ContractTotals;
import com.agricontract.rfq.application.dto.Membership;
import com.agricontract.rfq.application.dto.PageView;
import com.agricontract.rfq.application.dto.RfqSummaryView;
import com.agricontract.rfq.application.dto.RfqView;
import com.agricontract.rfq.application.exception.RfqNotFoundException;
import com.agricontract.rfq.application.port.ConsentPort;
import com.agricontract.rfq.application.port.ContractLinkStore;
import com.agricontract.rfq.application.port.MatchStore;
import com.agricontract.rfq.application.port.TransactionRunner;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqStatus;
import com.agricontract.rfq.domain.repository.RfqRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** getRfq, listMyRfqs and getRfqSummaryInternal. */
@Service
@RequiredArgsConstructor
public class ReadRfqs {

    private final RfqRepository rfqs;
    private final RfqAccess access;
    private final MatchStore matches;
    private final ContractLinkStore links;
    private final ConsentPort consents;
    private final TransactionRunner transactions;

    public RfqView get(Actor actor, UUID rfqId) {
        Membership member = access.reader(actor);
        Rfq rfq = transactions.inTransaction(() -> rfqs.findById(rfqId)).orElseThrow(RfqNotFoundException::new);
        access.requireOwner(rfq, member);
        return view(rfq);
    }

    public PageView<RfqView> list(Actor actor, String status, int page, int size) {
        Membership member = access.reader(actor);
        RfqStatus filter = status == null ? null : RfqStatus.valueOf(status);
        record Read(List<Rfq> rows, long total, Map<UUID, ContractTotals> totals, List<Integer> matchCounts) {
        }
        Read read = transactions.inTransaction(() -> {
            List<Rfq> rows = rfqs.findByOrganization(member.organizationId(), filter, page, size);
            List<Integer> counts = rows.stream().map(this::matchCount).toList();
            return new Read(rows, rfqs.countByOrganization(member.organizationId(), filter),
                    links.totals(rows.stream().map(Rfq::rfqId).toList()), counts);
        });
        List<Boolean> consent = buyerConsents(read.rows());
        List<RfqView> views = new ArrayList<>();
        for (int i = 0; i < read.rows().size(); i++) {
            Rfq rfq = read.rows().get(i);
            views.add(RfqMapping.view(rfq, read.matchCounts().get(i),
                    read.totals().getOrDefault(rfq.rfqId(), ContractTotals.NONE), consent.get(i)));
        }
        return PageView.of(views, page, size, read.total());
    }

    public RfqSummaryView summary(UUID rfqId) {
        return transactions.inTransaction(() -> rfqs.findById(rfqId)).map(RfqMapping::summary)
                .orElseThrow(RfqNotFoundException::new);
    }

    RfqView view(Rfq rfq) {
        record Read(Integer matchCount, ContractTotals totals) {
        }
        Read read = transactions.inTransaction(() -> new Read(matchCount(rfq), links.totals(rfq.rfqId())));
        boolean consent = consents.granted(List.of(ConsentCheck.buyer(rfq.rfqId()))).getFirst();
        return RfqMapping.view(rfq, read.matchCount(), read.totals(), consent);
    }

    /** null for a DRAFT (RfqResponse.matchCount). */
    private Integer matchCount(Rfq rfq) {
        return rfq.status() == RfqStatus.DRAFT ? null : (int) matches.count(rfq.rfqId(), rfq.version());
    }

    /** autoIntroductionEnabled comes from the consent ledger; checkConsentInternal takes 50 checks per call. */
    private List<Boolean> buyerConsents(List<Rfq> rows) {
        List<Boolean> answers = new ArrayList<>();
        for (int from = 0; from < rows.size(); from += MatchRfq.MAX_CONSENT_CHECKS) {
            List<ConsentCheck> checks = rows.subList(from, Math.min(rows.size(), from + MatchRfq.MAX_CONSENT_CHECKS))
                    .stream().map(rfq -> ConsentCheck.buyer(rfq.rfqId())).toList();
            answers.addAll(consents.granted(checks));
        }
        return answers;
    }
}
