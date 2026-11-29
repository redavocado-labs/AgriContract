package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.usecase.ReviewLevel2Reports.*;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.Set;

/** Reject unknown, duplicate, null and coerced values before invoking the application. */
public final class Level2ReviewRequestParser {
    private final JsonMapper json = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private final InspectionReportSubmissionParser results = new InspectionReportSubmissionParser();
    public CaseId caseId(String body) {
        var node = parse(body, Set.of("caseId", "emailNoticeId"));
        return new CaseId(text(node, "caseId"), optional(node, "emailNoticeId"));
    }
    public Review review(String body) {
        var node = parse(body, Set.of("decision", "commissionId", "normalizedResult", "externalVerificationStatus"));
        return new Review(text(node, "decision"), text(node, "commissionId"), result(node), optional(node, "externalVerificationStatus"));
    }
    public Manual manual(String body) {
        var node = parse(body, Set.of("fileId", "normalizedResult", "externalVerificationStatus"));
        if (!node.has("normalizedResult")) throw bad();
        return new Manual(text(node, "fileId"), result(node), optional(node, "externalVerificationStatus"));
    }
    private com.agricontract.inspection.domain.model.InspectionSettlementResultV1 result(JsonNode node) {
        if (!node.has("normalizedResult")) return null;
        try { return results.parseResult(node.get("normalizedResult")); }
        catch (IllegalArgumentException invalid) { throw bad(); }
    }
    private JsonNode parse(String body, Set<String> allowed) {
        try {
            var node = json.readTree(body);
            if (node == null || !node.isObject()) throw bad();
            node.fieldNames().forEachRemaining(key -> { if (!allowed.contains(key)) throw bad(); });
            return node;
        } catch (java.io.IOException | IllegalArgumentException invalid) { throw bad(); }
    }
    private static String text(JsonNode node, String key) {
        if (!node.has(key) || !node.get(key).isTextual()) throw bad();
        return node.get(key).textValue();
    }
    private static String optional(JsonNode node, String key) { return node.has(key) ? text(node, key) : null; }
    private static Level2IntakeException bad() { return new Level2IntakeException(400, "VALIDATION_ERROR"); }
}
