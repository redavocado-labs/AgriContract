package com.agricontract.inspection;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import com.agricontract.eventing.EventEnvelope;
import java.time.Instant;
import java.util.*;

public final class Level2Fixtures {
    public static String uuid() { return UUID.randomUUID().toString(); }
    public static Request request() {
        return new Request(uuid(), uuid(), uuid(), "Signed Org", uuid(), uuid(), "QUALITY", "BUYER", uuid(),
                Instant.parse("2026-11-20T05:00:00Z"), uuid(), uuid());
    }
    public static Commission commission() { var r = request(); return new Commission(uuid(), r,
            Instant.parse("2026-12-04T16:59:59.999Z"), "org@example.org"); }
    public static List<Recipient> recipients(Commission c) { return List.of(new Recipient(c.request().buyerId(), "buyer@example.org", "BUYER"),
            new Recipient(c.request().sellerId(), "seller@example.org", "SELLER"), new Recipient(null, c.requestEmail(), "INSPECTOR")); }
    public static EventEnvelope event(Request r) {
        return new EventEnvelope(UUID.fromString(r.eventId()), "inspection.level2_requested", 1, r.requestedAt(), "contract-service",
                r.breachCaseId(), r.correlationId(), null, null, Map.of("contractId", r.contractId(), "milestoneId", r.milestoneId(),
                "breachCaseId", r.breachCaseId(), "org", r.org(), "buyerId", r.buyerId(), "sellerId", r.sellerId(), "issueType", r.issueType(),
                "contestedByRole", r.contestedByRole(), "initiatedByActorId", r.initiatedByActorId(), "requestedAt", r.requestedAt().toString()));
    }
}
