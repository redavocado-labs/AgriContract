package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.ContractOverview;
import com.agricontract.contract.application.dto.MilestoneGuideViews.Action;
import com.agricontract.contract.application.dto.MilestoneGuideViews.NextStep;
import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MyWorkViews.Counts;
import com.agricontract.contract.application.dto.MyWorkViews.Task;
import com.agricontract.contract.application.dto.MyWorkViews.TaskType;
import com.agricontract.contract.application.dto.MyWorkViews.Tasks;
import com.agricontract.contract.application.dto.MyWorkViews.Upcoming;
import com.agricontract.contract.application.dto.MyWorkViews.UpcomingType;
import com.agricontract.contract.application.port.MyWorkReader;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractGuide;
import com.agricontract.contract.application.service.ContractViews;
import com.agricontract.contract.application.service.MilestoneGuide;
import com.agricontract.contract.application.service.MilestoneGuides;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.replacement.ReplacementRules;
import com.agricontract.contract.domain.model.termination.MutualTerminationRules;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * listMyContractTasks (#1051): what the caller must do now on their contracts, derived from the same guides as the
 * contract and milestone screens, so a task is listed exactly while its command would be accepted. CONTEST (D188) is a
 * right, not a duty, and leaves the list by itself.
 */
@Service
@RequiredArgsConstructor
public class ListMyContractTasksUseCase {
    static final int MAX_TASKS = 100;
    static final int MAX_UPCOMING = 20;
    static final int UPCOMING_DAYS = 14;

    private final ContractRepository contracts;
    private final ContractViews views;
    private final MyWorkReader reader;
    private final TransactionRunner transactions;

    public Tasks execute(String userId) {
        return transactions.inTransaction(() -> {
            List<Task> tasks = new ArrayList<>();
            List<Upcoming> upcoming = new ArrayList<>();
            for (Contract contract : contracts.findOpenOf(userId)) {
                ContractViews.Loaded loaded = views.load(contract, userId);
                contractTasks(loaded.facts(), tasks);
                boolean active = contract.getStatus() == ContractStatus.ACTIVE
                        && contract.getPendingTerminalDecisionId() == null;
                for (MilestoneGuides.Loaded milestone : loaded.milestones()) {
                    milestoneTasks(loaded.facts(), milestone, tasks);
                    if (active) {
                        upcoming(loaded.facts(), milestone, upcoming);
                    }
                }
            }
            tasks.sort(Comparator.comparing(Task::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(Task::contractId));
            upcoming.sort(Comparator.comparing(Upcoming::date).thenComparing(Upcoming::contractId)
                    .thenComparing(Upcoming::type));
            return new Tasks(tasks.stream().limit(MAX_TASKS).toList(), upcoming.stream().limit(MAX_UPCOMING).toList(),
                    counts(userId));
        });
    }

    private static void contractTasks(ContractGuide.Facts f, List<Task> tasks) {
        List<ContractOverview.Action> can = ContractGuide.actions(f);
        if (can.contains(ContractOverview.Action.SIGN)) {
            tasks.add(task(f, TaskType.SIGN, null, ContractGuide.signDeadline(f)));
        }
        if (can.contains(ContractOverview.Action.CONFIRM_TERMINATION)) {
            tasks.add(task(f, TaskType.CONFIRM_TERMINATION, null, MutualTerminationRules.open(f.terminations(),
                    f.now()).orElseThrow().expiresAt()));
        }
        if (can.contains(ContractOverview.Action.CONFIRM_REPLACEMENT)) {
            tasks.add(task(f, TaskType.CONFIRM_REPLACEMENT, null, ReplacementRules.open(f.replacements(),
                    f.now()).orElseThrow().expiresAt()));
        }
    }

    private static void milestoneTasks(ContractGuide.Facts f, MilestoneGuides.Loaded loaded, List<Task> tasks) {
        MilestoneGuide.Facts facts = loaded.facts();
        List<Action> can = MilestoneGuide.actions(facts);
        NextStep step = MilestoneGuide.nextStep(facts);
        String id = facts.milestone().milestoneId();
        BiFunction<Action, TaskType, Boolean> due = (action, type) -> can.contains(action)
                && tasks.add(task(f, type, id, step == null ? null : step.dueAt()));
        due.apply(Action.WEIGH, TaskType.WEIGH);
        due.apply(Action.RECEIVE, TaskType.RECEIVE);
        due.apply(Action.CONFIRM, TaskType.CONFIRM_OR_FLAG);
        due.apply(Action.RESPOND_TO_FLAG, TaskType.RESPOND_TO_FLAG);
        if (step != null && step.type() == StepType.CURE_FUNDING && step.dueAt() != null
                && f.role() == SignerRole.BUYER) {
            tasks.add(task(f, TaskType.CURE_FUNDING, id, step.dueAt()));
        }
        Instant contest = MilestoneGuide.contestDeadline(facts);
        if (contest != null) {
            tasks.add(task(f, TaskType.CONTEST, id, contest));
        }
    }

    /** Only what is not already a task of the caller: funding not asked yet, and deliveries not weighed yet. */
    private void upcoming(ContractGuide.Facts f, MilestoneGuides.Loaded loaded, List<Upcoming> upcoming) {
        Milestone m = loaded.facts().milestone();
        LocalDate today = LocalDate.ofInstant(f.now(), VietnamBusinessDays.ICT);
        if (m.fundingStatus() == FundingStatus.NOT_REQUESTED && within(today, m.fundingScheduledDate())) {
            upcoming.add(upcoming(f, UpcomingType.FUNDING, m, m.fundingScheduledDate()));
        }
        LocalDate delivery = loaded.summary().effectiveDeliveryDeadline();
        boolean waiting = m.status() == MilestoneStatus.CREATED
                || (m.status() == MilestoneStatus.IN_PROGRESS && f.role() == SignerRole.BUYER);
        if (waiting && within(today, delivery)) {
            upcoming.add(upcoming(f, UpcomingType.DELIVERY, m, delivery));
        }
    }

    private Counts counts(String userId) {
        Map<ContractStatus, Long> by = contracts.countByStatus(userId, null);
        return new Counts(by.getOrDefault(ContractStatus.ACTIVE, 0L),
                by.getOrDefault(ContractStatus.OFFERED, 0L) + by.getOrDefault(ContractStatus.NEGOTIATING, 0L),
                reader.contractsInDispute(userId), by.getOrDefault(ContractStatus.SETTLED, 0L));
    }

    private static boolean within(LocalDate today, LocalDate date) {
        return !date.isBefore(today) && !date.isAfter(today.plusDays(UPCOMING_DAYS));
    }

    private static Task task(ContractGuide.Facts f, TaskType type, String milestoneId, Instant dueAt) {
        return new Task(type, f.contract().getContractId().value(), milestoneId, f.contract().getProductName(),
                otherOrg(f), dueAt);
    }

    private static Upcoming upcoming(ContractGuide.Facts f, UpcomingType type, Milestone m, LocalDate date) {
        return new Upcoming(type, f.contract().getContractId().value(), m.milestoneId(),
                f.contract().getProductName(), otherOrg(f), date);
    }

    private static String otherOrg(ContractGuide.Facts f) {
        return f.role() == SignerRole.BUYER ? f.contract().getSellerOrgName() : f.contract().getBuyerOrgName();
    }
}
