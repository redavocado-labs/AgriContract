package com.agricontract.audit.infrastructure.web;

import com.agricontract.audit.domain.model.AuditRecord;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
record ReconciliationAuditRecord(String recordId, String subjectType, String subjectId, String sourceType,
                                 String sourceEventType, String sourceEventId, String causationId, String correlationId,
                                 String sourceHash, Content content, String recordHash, String prevHashGlobal,
                                 String prevHashSubject, String createdAt) {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    static ReconciliationAuditRecord from(StoredAuditRecord row) {
        if (!row.readable()) {
            throw new IllegalStateException("Unreadable audit record " + row.recordId());
        }
        AuditRecord record = row.record();
        return new ReconciliationAuditRecord(row.recordId(), record.subjectType().name(), record.subjectId(),
                record.sourceType(), record.sourceEventType(), record.sourceEventId(), record.causationId(),
                record.correlationId(), record.sourceHash(), project(record), row.recordHash(), row.prevHashGlobal(),
                row.prevHashSubject(), record.createdAt().toString());
    }

    private static Content project(AuditRecord record) {
        return switch (record.sourceEventType()) {
            case "milestone.settled" -> {
                BigDecimal actual = amount(record, "actualAmount");
                BigDecimal refund = amount(record, "lockedAmount").subtract(actual);
                if (refund.signum() < 0) {
                    throw new IllegalStateException("Settlement exceeds the locked amount on " + record.recordId());
                }
                yield settlement(record, actual, refund);
            }
            case "milestone.cancelled_with_penalty" -> {
                BigDecimal penalty = amount(record, "penaltyAmount");
                String decisionId = (String) record.content().get("remedyDecisionId");
                if (decisionId == null) {
                    throw new IllegalStateException("Missing remedy decision on " + record.recordId());
                }
                yield content(record, ZERO, penalty,
                        List.of(new MoneyLeg("CONTRACTUAL_PENALTY", decisionId, record.sourceEventId(), penalty)),
                        List.of());
            }
            case "milestone.level2_provisional_settled" -> settlement(record, amount(record, "sellerReleaseAmount"),
                    ZERO);
            case "milestone.level2_buffer_reconciled", "milestone.level2_terminal_settled" ->
                    settlement(record, amount(record, "sellerAdditionalReleaseAmount"),
                            amount(record, "buyerRefundAmount"));
            default -> content(record, ZERO, ZERO, List.of(), List.of());
        };
    }

    private static Content settlement(AuditRecord record, BigDecimal release, BigDecimal refund) {
        return content(record, release, ZERO, leg(record, "RELEASE_TO_SELLER", release),
                leg(record, "REFUND_TO_BUYER", refund));
    }

    private static List<MoneyLeg> leg(AuditRecord record, String entryType, BigDecimal amount) {
        return amount.signum() == 0 ? List.of() : List.of(new MoneyLeg(entryType, null, record.sourceEventId(), amount));
    }

    private static Content content(AuditRecord record, BigDecimal settled, BigDecimal seized, List<MoneyLeg> releases,
                                   List<MoneyLeg> refunds) {
        return new Content(record.subjectId(), (String) record.content().get("milestoneId"), settled.toPlainString(),
                seized.toPlainString(), record.sourceEventId(), releases, refunds);
    }

    private static BigDecimal amount(AuditRecord record, String field) {
        Object value = record.content().get(field);
        if (value instanceof String text && text.matches("[0-9]{1,16}\\.[0-9]{2}")) {
            return new BigDecimal(text);
        }
        throw new IllegalStateException("Invalid " + field + " on audit record " + record.recordId());
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    record Content(String contractId, String milestoneId, String settledAmount, String seizedAmount, String sourceEventId,
                   List<MoneyLeg> releaseLegs, List<MoneyLeg> refundLegs) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    record MoneyLeg(String entryType, String fundType, String remedyDecisionId, String remedyLegId, String sourceEventId,
                    String amount) {
        MoneyLeg(String entryType, String remedyDecisionId, String sourceEventId, BigDecimal amount) {
            this(entryType, "MILESTONE_PAYMENT", remedyDecisionId, null, sourceEventId, amount.toPlainString());
        }
    }
}
