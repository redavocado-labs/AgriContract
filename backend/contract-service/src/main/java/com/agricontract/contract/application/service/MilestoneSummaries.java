package com.agricontract.contract.application.service;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.FundingCureRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/** The computed values of MilestoneResponse, one place for the milestone and the contract read models (D84, D99). */
@Service
@RequiredArgsConstructor
public class MilestoneSummaries {
    private final VietnamBusinessDays calendar;
    private final FundingCureRepository cures;

    public MilestoneSummary of(Contract contract, Milestone milestone) {
        VndAmount price = milestone.effectiveUnitPrice() != null ? milestone.effectiveUnitPrice()
                : contract.getCoffeeTerms().snapshot().negotiated().agreedPrice();
        var cure = cures.find(milestone.milestoneId()).filter(c -> c.shownFor(milestone.fundingStatus())).orElse(null);
        return new MilestoneSummary(milestone, price, effectiveDeliveryDeadline(milestone), cure);
    }

    /**
     * expectedDeliveryDate + fundingDelayBusinessDays + graceDays, counted in Vietnam business days (MilestoneResponse,
     * design §6b).
     */
    public LocalDate effectiveDeliveryDeadline(Milestone milestone) {
        // D127: plus the business days force majeure reviews paused the deadline for.
        return deadline(milestone.expectedDeliveryDate(), milestone.fundingDelayBusinessDays() + milestone.graceDays()
                + milestone.forceMajeureDelayBusinessDays());
    }

    /** {@code days} Vietnam business days after {@code date}. */
    public LocalDate deadline(LocalDate date, int days) {
        int remaining = days;
        while (remaining > 0) {
            date = date.plusDays(1);
            if (calendar.isBusinessDay(date)) {
                remaining--;
            }
        }
        return date;
    }
}
