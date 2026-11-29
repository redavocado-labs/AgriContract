package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.TransactionRunner;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Contract Service owns eligibility. Invoked only by the validated internal command consumer. */
public final class InitiateLevel2Inspection {
    public record Request(String contractId, String milestoneId, String breachCaseId, String org,
            String buyerId, String sellerId, String issueType, String contestedByRole,
            String initiatedByActorId, Instant requestedAt, String eventId, String correlationId) { }
    public record Commission(String id, Request request, Instant reportDueAt, String requestEmail) { }
    public record Recipient(String userId, String email, String role) { }
    public interface VerifiedEmails { String get(String userId); }
    public interface OrganizationDirectory { String commissionContact(String org); }
    public interface Commissions {
        boolean hasOpen(String contractId, String milestoneId);
        boolean insertIfAbsent(Commission commission);
    }
    public interface Events { void append(Commission commission, List<Recipient> recipients, String intakeAddress); }
    private final VerifiedEmails emails;
    private final OrganizationDirectory organizations;
    private final Commissions commissions;
    private final Events events;
    private final Function<Instant, Instant> deadline;
    private final String intakeAddress;
    private final TransactionRunner transactions;

    public InitiateLevel2Inspection(VerifiedEmails emails, OrganizationDirectory organizations,
            Commissions commissions, Events events, Function<Instant, Instant> deadline, String intakeAddress, TransactionRunner transactions) {
        this.emails = emails; this.organizations = organizations; this.commissions = commissions;
        this.events = events; this.deadline = deadline; this.intakeAddress = intakeAddress; this.transactions = transactions;
    }

    /** Caller must include the processed-event claim and this work in one READ_COMMITTED transaction. */
    public void requested(Request request) {
        transactions.inExistingTransaction(() -> commission(request));
    }

    private void commission(Request request) {
        if (commissions.hasOpen(request.contractId(), request.milestoneId())) return;
        String contact = email(organizations.commissionContact(request.org()));
        var recipients = List.of(new Recipient(null, contact, "INSPECTOR"),
                new Recipient(request.buyerId(), email(emails.get(request.buyerId())), "BUYER"),
                new Recipient(request.sellerId(), email(emails.get(request.sellerId())), "SELLER"));
        var commission = new Commission(UUID.randomUUID().toString(), request, deadline.apply(request.requestedAt()), contact);
        String intake = email(intakeAddress);
        if (commissions.insertIfAbsent(commission)) events.append(commission, recipients, intake);
    }

    private static String email(String value) {
        if (value == null || value.length() > 254 || !value.matches("^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@"
                            + "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$"))
            throw new IllegalStateException("Valid commissioning email must be configured by its authoritative source");
        return value;
    }
}
