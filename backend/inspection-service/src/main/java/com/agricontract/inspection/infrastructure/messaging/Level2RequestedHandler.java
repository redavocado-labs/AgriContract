package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import com.agricontract.inspection.application.exception.UnknownLevel2OrganisationException;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Request;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class Level2RequestedHandler {
    private static final Set<String> FIELDS = Set.of("contractId", "milestoneId", "breachCaseId", "org",
            "buyerId", "sellerId", "issueType", "contestedByRole", "initiatedByActorId", "requestedAt");
    private final InitiateLevel2Inspection commissions;
    private final ProcessedEventStore processed;
    private final TransactionRunner transactions;
    public Level2RequestedHandler(InitiateLevel2Inspection commissions, ProcessedEventStore processed, TransactionRunner transactions) {
        this.commissions = commissions; this.processed = processed; this.transactions = transactions;
    }
    public void accept(EventEnvelope event) {
        Request request;
        try {
            var p = event.payload();
            if (!"inspection.level2_requested".equals(event.eventType()) || event.eventVersion() != 1
                    || !"contract-service".equals(event.producer()) || !p.keySet().containsAll(FIELDS)
                    || p.keySet().stream().anyMatch(key -> !FIELDS.contains(key)
                            && !Set.of("buyerOrganizationId", "sellerOrganizationId").contains(key))
                    || !Set.of("QUALITY", "QUANTITY").contains(text(p.get("issueType")))
                    || !Set.of("BUYER", "SELLER").contains(text(p.get("contestedByRole"))))
                throw new IllegalArgumentException();
            for (String key : Set.of("buyerOrganizationId", "sellerOrganizationId")) {
                if (p.get(key) != null) id(p.get(key));
            }
            String org = text(p.get("org"));
            if (org.length() > 255) throw new IllegalArgumentException();
            String correlation;
            try { correlation = id(event.correlationId()); }
            catch (IllegalArgumentException invalid) { correlation = event.eventId().toString(); }
            request = new Request(id(p.get("contractId")), id(p.get("milestoneId")), id(p.get("breachCaseId")), org,
                    id(p.get("buyerId")), id(p.get("sellerId")), text(p.get("issueType")), text(p.get("contestedByRole")),
                    id(p.get("initiatedByActorId")), OffsetDateTime.parse(text(p.get("requestedAt"))).toInstant(),
                    event.eventId().toString(), correlation);
        } catch (IllegalArgumentException | java.time.DateTimeException invalid) {
            throw new InvalidEventPayloadException("Invalid Level 2 command; inspect the restricted DLQ");
        }
        try {
            transactions.inReadCommittedTransaction(() -> {
                if (processed.markProcessed("inspection.level2_requested", event)) commissions.requested(request);
            });
        } catch (UnknownLevel2OrganisationException unavailableOrganisation) {
            org.slf4j.LoggerFactory.getLogger(getClass()).error(
                    "level2_command_rejected eventId={} contractId={} milestoneId={} reason=organisation_unknown",
                    event.eventId(), request.contractId(), request.milestoneId());
            throw unavailableOrganisation;
        }
    }
    private static String text(Object value) {
        if (!(value instanceof String s) || s.isBlank()) throw new IllegalArgumentException();
        return s;
    }
    private static String id(Object value) {
        String s = text(value), canonical = UUID.fromString(s).toString();
        if (!canonical.equalsIgnoreCase(s)) throw new IllegalArgumentException();
        return canonical;
    }
}
