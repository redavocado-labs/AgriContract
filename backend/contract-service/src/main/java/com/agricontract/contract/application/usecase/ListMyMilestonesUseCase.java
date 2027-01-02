package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.MyWorkViews.MilestoneRow;
import com.agricontract.contract.application.dto.MyWorkViews.StoredMilestone;
import com.agricontract.contract.application.port.MyWorkReader;
import com.agricontract.contract.application.service.MilestoneSummaries;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.VndAmount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * listMyMilestones (#1051): the milestones whose funding date or delivery deadline falls in from..to, both included.
 * The deadline is the effective one, the same the milestone shows. amount is the locked batch, or before the lock what
 * it will be at the current price.
 */
@Service
@RequiredArgsConstructor
public class ListMyMilestonesUseCase {
    static final int MAX_DAYS = 366;
    static final int MAX_ROWS = 500;

    private final MyWorkReader reader;
    private final MilestoneSummaries summaries;

    public List<MilestoneRow> execute(String userId, LocalDate from, LocalDate to, SignerRole role) {
        if (from.getYear() < 1 || from.getYear() > 9998) {
            throw new IllegalArgumentException("from must be a date of the years 1 to 9998");
        }
        if (to.isBefore(from) || to.isAfter(from.plusDays(MAX_DAYS))) {
            throw new IllegalArgumentException("to must be from 0 to " + MAX_DAYS + " days after from");
        }
        return reader.milestones(userId, role, from, to).stream().map(this::row)
                .filter(r -> in(r.fundingDate(), from, to) || in(r.deliveryDeadline(), from, to))
                .sorted(Comparator.comparing((MilestoneRow r) -> in(r.fundingDate(), from, to) ? r.fundingDate()
                                : r.deliveryDeadline())
                        .thenComparing(MilestoneRow::contractId).thenComparing(MilestoneRow::milestoneIndex))
                .limit(MAX_ROWS).toList();
    }

    private MilestoneRow row(StoredMilestone m) {
        return new MilestoneRow(m.contractId(), m.milestoneId(), m.milestoneIndex(), m.productName(),
                m.counterpartyOrgName(), m.status(), m.fundingDate(),
                summaries.deadline(m.expectedDeliveryDate(), m.delayDays()), m.quantityKg(),
                m.batchAmount() != null ? new VndAmount(m.batchAmount())
                        : VndAmount.ofDong(m.quantityKg().multiply(m.unitPrice())));
    }

    private static boolean in(LocalDate date, LocalDate from, LocalDate to) {
        return !date.isBefore(from) && !date.isAfter(to);
    }
}
