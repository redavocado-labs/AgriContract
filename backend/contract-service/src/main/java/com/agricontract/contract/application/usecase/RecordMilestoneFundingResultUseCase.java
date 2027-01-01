package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.repository.ContractMomentRepository;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneFundingResultCommand;
import com.agricontract.contract.application.exception.MilestoneFundingRefusedException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.FundingStatusMail;
import com.agricontract.contract.application.port.MilestoneNotificationSettings;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.milestone.InvalidMilestoneTransitionException;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.FundingCureRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * escrow.milestone_funded / escrow.milestone_funding_failed (D64). Runs in the consumer's transaction, under the
 * contract lock and then the milestone lock.
 * <ul>
 *   <li>Funded: LOCKED, the milestone moves CREATED → IN_PROGRESS and fundingDelayBusinessDays is counted from the
 *       request to the lock on the Vietnam calendar, for every milestone (the delivery deadline moves by it).</li>
 *   <li>Failed: FUNDING_FAILED with the reason, and the FUNDING_FAILED mail to buyer, seller and operator (D96). The
 *       cure window only starts when the bank explicitly reports insufficient balance (#239).</li>
 *   <li>The same result again: nothing to do.</li>
 *   <li>Unknown milestone, another contract's milestone, or a state that does not allow it: refused to the DLQ.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecordMilestoneFundingResultUseCase {
    private final MilestoneRepository milestones;
    private final ContractRepository contracts;
    private final ContractEventPublisher events;
    private final ContractMomentRepository moments;
    private final MilestoneNotificationSettings notifications;
    private final VietnamBusinessDays calendar;
    private final Clock clock;
    private final FundingCureRepository cures;

    public void funded(MilestoneFundingResultCommand command) {
        lockContract(command);
        Milestone milestone = load(command);
        try {
            int delay = milestone.fundingRequestedAt() == null ? 0
                    : calendar.businessDaysBetween(milestone.fundingRequestedAt(), command.lockedAt());
            if (!milestone.recordFunded(command.lockedAt(), delay)) {
                log.info("event=milestone_funded_duplicate milestoneId={} eventId={}", command.milestoneId(),
                        command.eventId());
                return;
            }
            milestones.update(milestone);
            log.info("event=milestone_funded contractId={} milestoneId={} fundingDelayBusinessDays={}",
                    command.contractId(), command.milestoneId(), delay);
        } catch (InvalidMilestoneTransitionException | IllegalArgumentException e) {
            throw new MilestoneFundingRefusedException("escrow.milestone_funded " + command.eventId() + ": "
                    + e.getMessage(), e);
        }
    }

    public void failed(MilestoneFundingResultCommand command) {
        Contract contract = lockContract(command);
        Milestone milestone = load(command);
        try {
            if (!milestone.recordFundingFailed(command.reason())) {
                log.info("event=milestone_funding_failed_duplicate milestoneId={} eventId={}",
                        command.milestoneId(), command.eventId());
                return;
            }
            milestones.update(milestone);
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            moments.append(new ContractMoment(command.contractId(), ContractMoment.Type.FUNDING_FAILED, null,
                    milestone.milestoneIndex(), milestone.batchAmount(), now));
            FundingCure current = cures.find(milestone.milestoneId()).orElse(null);
            FundingCure cure = current == null
                    ? FundingCure.INSUFFICIENT_BALANCE.equals(command.reason())
                            ? new FundingCure(calendar.deadline(now, notifications.fundingCureBusinessDays()), null, null)
                            : null
                    : current.accountForFailure(command.reason(), now, calendar);
            if (cure != null) {
                cures.save(milestone.milestoneId(), cure);
            }
            Instant deadline = cure != null && cure.pausedAt() == null && cure.decidedAt() == null
                    ? cure.deadline() : null;
            events.milestoneFundingStatusRequested(contract, milestone, FundingStatusMail.FUNDING_FAILED, deadline,
                    command.reason(), notifications.operatorEmail(), now);
            log.warn("event=milestone_funding_failed contractId={} milestoneId={}", command.contractId(),
                    command.milestoneId());
        } catch (InvalidMilestoneTransitionException e) {
            throw new MilestoneFundingRefusedException("escrow.milestone_funding_failed " + command.eventId() + ": "
                    + e.getMessage(), e);
        }
    }

    private Contract lockContract(MilestoneFundingResultCommand command) {
        return contracts.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new MilestoneFundingRefusedException("Funding result " + command.eventId()
                        + " for unknown contract " + command.contractId()));
    }

    private Milestone load(MilestoneFundingResultCommand command) {
        Milestone milestone = milestones.findByIdForUpdate(command.milestoneId())
                .orElseThrow(() -> new MilestoneFundingRefusedException("Funding result " + command.eventId()
                        + " for unknown milestone " + command.milestoneId()));
        if (!milestone.contractId().equals(command.contractId())) {
            throw new MilestoneFundingRefusedException("Funding result " + command.eventId() + ": milestone "
                    + command.milestoneId() + " does not belong to contract " + command.contractId());
        }
        return milestone;
    }
}
