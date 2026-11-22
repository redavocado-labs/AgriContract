package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The transport is deliberately not exposed until the contract and contact sources are approved. */
public final class InitiateLevel2Inspection {
    public enum VerificationType { HARDCODED_MAJOR, BOA_VERIFIED, ARBITRATOR_AD_HOC }
    public record Actor(String id, boolean arbitrator) { }
    public record ContractSnapshot(boolean eligible, String org, String buyerId, String sellerId) { }
    public record Verification(VerificationType type, String reference, String verifiedBy, Instant verifiedAt) { }
    public record Commission(String id, String contractId, String org, Instant requestedAt, Verification verification) { }
    public record Recipient(String userId, String email, String role) { }
    public interface ActorContext { Actor current(); }
    /** Must return current authoritative routing and signed terms, not caller-provided fields. */
    public interface Contracts { ContractSnapshot get(String contractId); }
    public interface VerifiedEmails { String get(String userId); }
    public interface OrganizationDirectory {
        boolean isMajor(String org);
        String contact(String org);
        /** Record a human BoA decision for reuse in the same transaction as the commission. */
        void rememberBoa(String org, Verification verification);
    }
    public interface Commissions { void insert(Commission commission); }
    public interface Events { void append(Commission commission, List<Recipient> recipients, String intakeAddress, String correlationId); }

    private final ActorContext actors;
    private final Contracts contracts;
    private final VerifiedEmails emails;
    private final OrganizationDirectory organizations;
    private final Commissions commissions;
    private final Events events;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final String intakeAddress;

    public InitiateLevel2Inspection(ActorContext actors, Contracts contracts, VerifiedEmails emails,
            OrganizationDirectory organizations, Commissions commissions, Events events,
            TransactionRunner transactions, Clock clock, String intakeAddress) {
        this.actors = actors; this.contracts = contracts; this.emails = emails;
        this.organizations = organizations; this.commissions = commissions; this.events = events;
        this.transactions = transactions; this.clock = clock; this.intakeAddress = intakeAddress;
    }

    public Commission execute(String contractId, VerificationType type, String reference) {
        Actor actor = actors.current();
        if (actor == null || !actor.arbitrator()) throw new SecurityException("ARBITRATOR required");
        id(actor.id()); id(contractId);
        ContractSnapshot snapshot = contracts.get(contractId);
        if (snapshot == null || !snapshot.eligible()) throw new IllegalStateException("Level 2 is not eligible");
        String org = required(snapshot.org());
        if (org.length() > 255) throw new IllegalArgumentException("Organization too long");
        id(snapshot.buyerId()); id(snapshot.sellerId());
        if (type == null) throw new IllegalArgumentException("Verification type required");
        Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Verification verification;
        if (type == VerificationType.HARDCODED_MAJOR) {
            if (!organizations.isMajor(org)) throw new IllegalArgumentException("Organization is not an approved major");
            verification = new Verification(type, null, null, null);
        } else {
            String evidence = required(reference);
            if (evidence.length() > 255) throw new IllegalArgumentException("Reference too long");
            verification = new Verification(type, evidence, actor.id(), now);
        }
        List<Recipient> recipients = List.of(
                new Recipient(snapshot.buyerId(), email(emails.get(snapshot.buyerId())), "BUYER"),
                new Recipient(snapshot.sellerId(), email(emails.get(snapshot.sellerId())), "SELLER"),
                new Recipient(null, email(organizations.contact(org)), "INSPECTOR"));
        String intake = email(intakeAddress);
        Commission commission = new Commission(UUID.randomUUID().toString(), contractId, org, now, verification);
        String correlation = UUID.randomUUID().toString();
        return transactions.inTransaction(() -> {
            commissions.insert(commission);
            if (type == VerificationType.BOA_VERIFIED) organizations.rememberBoa(org, verification);
            events.append(commission, recipients, intake, correlation);
            return commission;
        });
    }

    private static String required(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Required value missing");
        return value;
    }
    private static String email(String value) {
        required(value);
        if (value.length() > 254 || !value.matches("^[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+$"))
            throw new IllegalArgumentException("Invalid email");
        return value;
    }
    private static void id(String value) {
        if (!UUID.fromString(required(value)).toString().equalsIgnoreCase(value))
            throw new IllegalArgumentException("Invalid UUID");
    }
}
