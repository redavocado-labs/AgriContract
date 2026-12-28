package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.domain.service.AssignmentDeclinePolicy;

import com.agricontract.inspection.application.port.InspectionSnapshots;

import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.application.dto.StaffAccountChangedCommand;
import com.agricontract.inspection.application.port.AssignmentAlerts;
import com.agricontract.inspection.application.port.AssignmentWaitingRepository;
import com.agricontract.inspection.application.port.InspectorEligibilityPort;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.domain.model.TimedAssignment;
import com.agricontract.inspection.domain.model.WaitingAssignment;
import com.agricontract.inspection.domain.repository.AssignmentLifecycleRepository;
import com.agricontract.inspection.domain.repository.Level15ReportRepository;
import com.agricontract.calendar.VietnamBusinessDays;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ManageLevel15Assignments {
    private static final Logger LOG = LoggerFactory.getLogger(ManageLevel15Assignments.class);
    private static final int BATCH_SIZE = 100;
    private final AssignmentLifecycleRepository assignments;
    private final Level15ReportRepository reports;
    private final InspectorEligibilityPort inspectors;
    private final VietnamBusinessDays calendar;
    private final RandomGenerator random;
    private final AssignmentAlerts alerts;
    private final Clock clock;
    private final TransactionRunner transactions;
    private final AssignmentWaitingRepository waiting;
    @lombok.NonNull private final Duration freeCancellationWindow;
    private final InspectionSnapshots snapshots;

    public void requested(Level15AssignmentRequestedCommand request) {
        transactions.inReadCommittedTransaction(() -> {
            assignments.lock(request.contractId(), request.milestoneId());
            if (assignments.active(request.contractId(), request.milestoneId()).isPresent()) {
                return;
            }
            if (waiting.lock(new WaitingAssignment.Key(request.contractId(), request.milestoneId())).isPresent()) return;
            // Keep this request's signed context while waiting and copy it onto each new commission.
            snapshots.retain(request);
            pick(request.contractId(), request.milestoneId(), request.reportDueBusinessDays(),
                    request.initiatedByActorId(), "contract-service",
                    WaitingAssignment.Reason.NO_ELIGIBLE, Set.of(), request.correlationId(), request.eventId().toString());
        });
    }

    public void cancel(String contract, String milestone, Instant cancelledAt, String correlationId, String eventId) {
        transactions.inReadCommittedTransaction(() -> {
            assignments.lock(contract, milestone);
            var pending = waiting.lock(new WaitingAssignment.Key(contract, milestone));
            var active = assignments.active(contract, milestone);
            if (pending.isPresent() && active.isPresent()) {
                throw new IllegalStateException("Waiting request has an active assignment");
            }
            if (pending.isPresent()) {
                waiting.delete(pending.get().key());
                alerts.waitingChanged(pending.get(), AssignmentAlerts.Stage.CANCELLED, correlationId, eventId);
            } else if (active.isPresent()) {
                var assignment = active.get();
                String email = inspectors.loadInspectorEmail(assignment.inspectorId());
                // The event can be created while a waiting retry owns the milestone lock.
                // Keep the source timestamp intact; the lifecycle row cannot end before it starts.
                Instant endedAt = cancelledAt.isBefore(assignment.assignedAt()) ? assignment.assignedAt() : cancelledAt;
                if (!assignments.end(assignment.commissionId(), endedAt)) {
                    throw new IllegalStateException("Assignment already ended");
                }
                alerts.cancelled(assignment, email, correlationId, eventId);
                if (cancelledAt.isBefore(assignment.assignedAt())) {
                    alerts.cancellationTimeAdjusted(eventId, assignment, cancelledAt);
                }
            } else {
                alerts.cancellationNoop(eventId, contract, milestone);
            }
        });
    }

    public void timeout(String commissionId) {
        transactions.inReadCommittedTransaction(() -> {
            var initial = assignments.find(commissionId).orElseThrow();
            assignments.lock(initial.contractId(), initial.milestoneId());
            var current = assignments.active(initial.contractId(), initial.milestoneId());
            Instant now = now();
            if (current.isEmpty() || !current.get().commissionId().equals(commissionId)) {
                return;
            }
            var old = current.get();
            if (old.reportDueAt().isAfter(now)) {
                return;
            }
            replace(old, old.reportDueAt(), UUID.randomUUID().toString(), null);
        });
    }

    public void decline(String commissionId, String inspectorId, String correlationId) {
        transactions.inExistingTransaction(() -> {
            var initial = assignments.find(commissionId).orElseThrow(() -> declineFailure(
                    Level2OperationException.Code.ASSIGNMENT_NOT_FOUND));
            if (!initial.inspectorId().equals(inspectorId)) throw declineFailure(
                    Level2OperationException.Code.FORBIDDEN);
            assignments.lock(initial.contractId(), initial.milestoneId());
            var current = assignments.active(initial.contractId(), initial.milestoneId());
            Instant at = clock.instant();
            if (current.isEmpty() || !current.get().commissionId().equals(commissionId)
                    || !AssignmentDeclinePolicy.allowed(
                            current.get().endedAt(), current.get().freeCancelUntil(), at)
                    || reports.hasConfirmedReport(commissionId)) throw declineFailure(
                    Level2OperationException.Code.ASSIGNMENT_STATE_CONFLICT);
            // The same replacement path as timeout and staff changes: previous-assignee exclusion,
            // licence checks, D49 waiting, fresh deadlines and outbox writes remain authoritative.
            replace(current.get(), at.truncatedTo(ChronoUnit.MICROS), correlationId, null);
        });
    }

    private static Level2OperationException declineFailure(
            Level2OperationException.Code code) {
        return new Level2OperationException(code);
    }

    public void staffChanged(StaffAccountChangedCommand change) {
        if (!"INSPECTOR".equals(change.role())) {
            return;
        }
        switch (change.action()) {
            case LOCKED -> reassignInspector(change, null);
            case LICENCE_SHORTENED -> reassignInspector(change,
                    Objects.requireNonNull(change.authorizationExpiresAt()));
            case CREATED, UNLOCKED -> { }
        }
    }

    private void reassignInspector(StaffAccountChangedCommand change, Instant expiry) {
        transactions.inExistingTransaction(() -> {
            // Lock order is inspector, milestone, then candidate inspector. InnoDB resolves
            // any deadlock with concurrent picks and the failed message is retried.
            assignments.lockInspector(change.userId());
            for (var candidate : assignments.activeForInspector(change.userId())) {
                if (expiry != null && candidate.reportDueAt().isBefore(expiry)) {
                    continue;
                }
                assignments.lock(candidate.contractId(), candidate.milestoneId());
                var active = assignments.active(candidate.contractId(), candidate.milestoneId());
                if (active.isEmpty() || !active.get().commissionId().equals(candidate.commissionId())
                        || reports.hasConfirmedReport(candidate.commissionId())) {
                    continue;
                }
                Instant endedAt = now();
                replace(candidate, endedAt.isBefore(candidate.assignedAt()) ? candidate.assignedAt() : endedAt,
                        change.correlationId(), change.eventId().toString());
            }
        });
    }

    private void replace(TimedAssignment old, Instant endedAt, String correlationId, String causationId) {
        if (!assignments.end(old.commissionId(), endedAt)) {
            throw new IllegalStateException("Assignment already ended");
        }
        pick(old.contractId(), old.milestoneId(), old.reportDueBusinessDays(), old.initiatedByActorId(),
                old.assignedByService(), WaitingAssignment.Reason.ALL_EXCLUDED,
                assignments.previousInspectors(old.contractId(), old.milestoneId()), correlationId, causationId);
    }

    private void pick(String contract, String milestone, int days, String actor, String service,
                      WaitingAssignment.Reason reason, Set<String> excluded, String correlationId, String causationId) {
        Instant attempted = now();
        var pending = new WaitingAssignment(contract, milestone, reason, days, service, actor,
                attempted, attempted, null);
        // Reserve the key under the milestone guard without a missing-row gap lock.
        if (!waiting.tryReserve(pending)) {
            if (reason == WaitingAssignment.Reason.ALL_EXCLUDED) {
                throw new IllegalStateException("Active assignment has a waiting request");
            }
            return;
        }
        if (tryAssign(pending, excluded, correlationId, causationId)) {
            waiting.delete(pending.key());
        } else {
            attempted = now();
            LocalDate startDate = attempted.atZone(VietnamBusinessDays.ICT).toLocalDate();
            LocalDate reminder = calendar.isBusinessDay(startDate) ? startDate : null;
            waiting.started(pending.key(), attempted, reminder);
            pending = new WaitingAssignment(contract, milestone, reason, days, service, actor,
                    attempted, attempted, reminder);
            alerts.waitingChanged(pending, AssignmentAlerts.Stage.WAITING_STARTED, correlationId, causationId);
        }
    }

    private boolean tryAssign(WaitingAssignment pending, Set<String> excluded, String correlationId, String causationId) {
        // The complete authoritative pool is fetched for each attempt. No local registry or cached eligibility.
        var pool = inspectors.loadEligibleInspectors();
        int days = pending.reportDueBusinessDays();
        Instant deadline = calendar.deadline(now(), days);
        var candidates = new ArrayList<>(pool.stream().distinct()
                .filter(candidate -> !excluded.contains(candidate.userId()) && candidate.licensedPast(deadline))
                .toList());
        while (!candidates.isEmpty()) {
            var candidate = candidates.remove(random.nextInt(candidates.size()));
            assignments.lockInspector(candidate.userId());
            // The existing notification lookup also refreshes eligibility after taking the inspector lock.
            var recipient = inspectors.loadAssignmentRecipient(candidate.userId());
            Instant assigned = now();
            Instant actualDeadline = calendar.deadline(assigned, days);
            if (!candidate.licensedPast(actualDeadline) || !recipient.eligibility().isEligibleAt(actualDeadline)) {
                continue;
            }
            var assignment = new TimedAssignment(UUID.randomUUID().toString(), pending.contractId(),
                    pending.milestoneId(), candidate.userId(), assigned, null, days, actualDeadline,
                    pending.initiatedByActorId(), pending.assignedByService(), assigned.plus(freeCancellationWindow));
            assignments.insert(assignment);
            alerts.assigned(assignment, recipient.email(), correlationId, causationId);
            return true;
        }
        return false;
    }

    public void retryWaiting(WaitingAssignment.Key key) {
        transactions.inReadCommittedTransaction(() -> {
            // Same lock order as requested/timeout: milestone guard, then waiting row.
            // Both are nonblocking so another worker can continue with unrelated rows.
            if (!assignments.tryLock(key.contractId(), key.milestoneId())) {
                return;
            }
            var locked = waiting.lockSkippingLocked(key);
            if (locked.isEmpty()) {
                return;
            }
            var pending = locked.get();
            // Preserve the row for investigation if an invariant was already violated.
            if (assignments.active(key.contractId(), key.milestoneId()).isPresent()) {
                throw new IllegalStateException("Waiting request has an active assignment");
            }
            var excluded = assignments.previousInspectors(key.contractId(), key.milestoneId());
            if (tryAssign(pending, excluded, UUID.randomUUID().toString(), null)) {
                waiting.delete(key);
                alerts.waitingChanged(pending, AssignmentAlerts.Stage.ASSIGNED, UUID.randomUUID().toString(), null);
                return;
            }
            Instant attempted = now();
            LocalDate today = attempted.atZone(VietnamBusinessDays.ICT).toLocalDate();
            LocalDate reminder = pending.lastReminderOn();
            if (calendar.isBusinessDay(today) && !today.equals(reminder)) {
                alerts.waitingChanged(pending, AssignmentAlerts.Stage.STILL_WAITING, UUID.randomUUID().toString(), null);
                reminder = today;
            }
            waiting.attempted(key, attempted, reminder);
        });
    }

    /** #129 must call this inside its report confirmation transaction, after its authorization checks.
     * A stale/foreign assignment fails the whole confirmation transaction. No independent commit is allowed.
     */
    public void closeConfirmed(String contract, String milestone, String commission, String inspector, Instant confirmedAt) {
        transactions.inExistingTransaction(() -> {
            assignments.lock(contract, milestone);
            var active = assignments.active(contract, milestone).orElseThrow(() -> new IllegalStateException("No active assignment"));
            if (!active.commissionId().equals(commission) || !active.inspectorId().equals(inspector)
                    || confirmedAt == null || confirmedAt.isBefore(active.assignedAt()) || confirmedAt.isAfter(clock.instant())
                    || !confirmedAt.isBefore(active.reportDueAt())) {
                throw new IllegalStateException("Report does not match active assignment");
            }
            if (!assignments.end(commission, confirmedAt)) {
                throw new IllegalStateException("Assignment already ended");
            }
        });
    }

    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }

    public void timeoutOverdue() {
        for (var assignment : assignments.overdue(clock.instant(), BATCH_SIZE)) {
            try { timeout(assignment.commissionId()); }
            catch (RuntimeException failure) {
                LOG.warn("inspection_assignment_timeout_failed audience=OPERATOR commissionId={}", assignment.commissionId());
            }
        }
    }

    public void retryPending() {
        WaitingAssignment.Key after = null;
        while (true) {
            var page = waiting.pendingAfter(after, BATCH_SIZE);
            for (WaitingAssignment.Key key : page) {
                try {
                    retryWaiting(key);
                } catch (RuntimeException failure) {
                    // The use case transaction has rolled back; continue with other pending requests.
                    LOG.warn("inspection_assignment_waiting_retry_failed contractId={} milestoneId={} failure={}",
                            key.contractId(), key.milestoneId(), failure.getClass().getSimpleName());
                }
            }
            if (page.size() < BATCH_SIZE) {
                return;
            }
            after = page.getLast();
        }
    }
}
