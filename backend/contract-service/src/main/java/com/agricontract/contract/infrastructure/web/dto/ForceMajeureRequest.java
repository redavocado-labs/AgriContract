package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecision;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** ForceMajeureClaimRequest and ForceMajeureResolveRequest (golden-flow-api.yaml, D127). Unknown fields are refused. */
public final class ForceMajeureRequest {
    private static final int MAX_FILES = 10;

    private ForceMajeureRequest() {
    }

    /** Every key required; lateReason may be null, evidenceFileIds 1..10 unique uuids. */
    public record Claim(LocalDate eventKnownOn, BigDecimal remainingQuantityKg, String lateReason,
                        List<String> evidenceFileIds, ConsentInput consent) {
        public static Claim parse(ObjectMapper mapper, String body) {
            JsonNode root = object(mapper, body, Set.of("eventKnownOn", "remainingQuantityKg", "lateReason",
                    "evidenceFileIds", "consent"));
            LocalDate known;
            JsonNode date = root.get("eventKnownOn");
            if (date == null || !date.isTextual()) {
                throw new IllegalArgumentException("eventKnownOn is required (YYYY-MM-DD)");
            }
            try {
                known = LocalDate.parse(date.asText());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("eventKnownOn must be a date (YYYY-MM-DD)");
            }
            JsonNode qty = root.get("remainingQuantityKg");
            if (qty == null || !qty.isNumber()) {
                throw new IllegalArgumentException("remainingQuantityKg is required (a number of kg)");
            }
            if (!root.has("lateReason")) {
                throw new IllegalArgumentException("lateReason is required (null inside the report window)");
            }
            JsonNode reason = root.get("lateReason");
            if (!reason.isNull() && (!reason.isTextual() || reason.asText().isEmpty()
                    || reason.asText().length() > 1000)) {
                throw new IllegalArgumentException("lateReason must be null or 1 to 1000 characters");
            }
            JsonNode files = root.get("evidenceFileIds");
            if (files == null) {
                throw new IllegalArgumentException("evidenceFileIds is required");
            }
            return new Claim(known, qty.decimalValue(), reason.isNull() ? null : reason.asText(), fileIds(files),
                    readConsent(root));
        }
    }

    public record Resolve(ForceMajeureDecision decision, ConsentInput consent) {
        public static Resolve parse(ObjectMapper mapper, String body) {
            JsonNode root = object(mapper, body, Set.of("decision", "consent"));
            JsonNode decision = root.get("decision");
            if (decision == null || !decision.isTextual()) {
                throw new IllegalArgumentException("decision is required (APPROVED or REJECTED)");
            }
            ForceMajeureDecision value;
            try {
                value = ForceMajeureDecision.valueOf(decision.asText());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("decision must be APPROVED or REJECTED");
            }
            return new Resolve(value, readConsent(root));
        }
    }

    private static ConsentInput readConsent(JsonNode root) {
        JsonNode node = root.get("consent");
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("consent is required");
        }
        node.fieldNames().forEachRemaining(name -> {
            if (!name.equals("statementVersion") && !name.equals("presentedContentHash")) {
                throw new IllegalArgumentException("Unknown field consent." + name);
            }
        });
        JsonNode version = node.get("statementVersion");
        JsonNode hash = node.get("presentedContentHash");
        return new ConsentInput(version == null || !version.isTextual() ? null : version.asText(),
                hash == null || !hash.isTextual() ? null : hash.asText());
    }

    private static JsonNode object(ObjectMapper mapper, String body, Set<String> keys) {
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Body is not valid JSON: " + e.getOriginalMessage(), e);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Body must be a JSON object");
        }
        root.fieldNames().forEachRemaining(name -> {
            if (!keys.contains(name)) {
                throw new IllegalArgumentException("Unknown field " + name);
            }
        });
        return root;
    }

    private static List<String> fileIds(JsonNode node) {
        if (!node.isArray() || node.size() < 1 || node.size() > MAX_FILES) {
            throw new IllegalArgumentException("evidenceFileIds must hold 1 to " + MAX_FILES + " file ids");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode item : node) {
            String id;
            try {
                id = UUID.fromString(item.isTextual() ? item.asText() : "").toString();
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("evidenceFileIds must be an array of file ids (uuid)");
            }
            if (!ids.add(id)) {
                throw new IllegalArgumentException("evidenceFileIds must not repeat a file id");
            }
        }
        return new ArrayList<>(ids);
    }
}
