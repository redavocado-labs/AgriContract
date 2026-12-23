package com.agricontract.bank.infrastructure.client;

import com.agricontract.bank.application.dto.AuditedMilestone;
import com.agricontract.bank.application.exception.AuditUnavailableException;
import com.agricontract.bank.application.port.AuditMilestoneReader;
import com.agricontract.bank.domain.model.EntryType;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static com.agricontract.bank.domain.model.EntryType.CONTRACTUAL_PENALTY;
import static com.agricontract.bank.domain.model.EntryType.REFUND_TO_BUYER;
import static com.agricontract.bank.domain.model.EntryType.RELEASE_TO_SELLER;

@Component
public class InternalAuditClient implements AuditMilestoneReader {
    private static final String SOURCE_TYPE = "MILESTONE_EVENT";
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final RestClient client;

    public InternalAuditClient(RestClient.Builder builder,
                               @Value("${bank.reconciliation.audit-service-url}") String baseUrl,
                               @Value("${service.internal-secret}") String secret,
                               @Value("${bank.reconciliation.audit-timeout}") Duration timeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        this.client = builder.baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader("X-Internal-Secret", secret).build();
    }

    @Override
    public List<String> findContracts(Instant from, Instant to) {
        return read(() -> {
            JsonNode body = client.get().uri(uri -> uri.path("/internal/v1/audit/contract-ids")
                            .queryParam("sourceType", SOURCE_TYPE)
                            .queryParam("from", from).queryParam("to", to).build())
                    .retrieve().body(JsonNode.class);
            if (body == null || !body.isArray()) {
                throw new AuditUnavailableException("expected AuditedContractIds");
            }
            List<String> contractIds = new ArrayList<>();
            for (JsonNode id : body) {
                contractIds.add(UUID.fromString(id.asText()).toString());
            }
            return contractIds;
        });
    }

    @Override
    public List<AuditedMilestone> findMilestones(String contractId, Instant from, Instant to) {
        return read(() -> {
            JsonNode body = client.get().uri(uri -> uri.path("/internal/v1/audit/records")
                            .queryParam("contractId", contractId).queryParam("sourceType", SOURCE_TYPE)
                            .queryParam("from", from).queryParam("to", to).build())
                    .retrieve().body(JsonNode.class);
            if (body == null || !body.isArray()) {
                throw new AuditUnavailableException("expected an AuditRecordList");
            }
            List<AuditedMilestone> milestones = new ArrayList<>();
            for (JsonNode record : body) {
                String eventType = text(record, "sourceEventType");
                if ("milestone.settled".equals(eventType) || "milestone.cancelled_with_penalty".equals(eventType)) {
                    milestones.add(parseMilestone(record, contractId, eventType));
                }
            }
            return milestones;
        });
    }

    private static <T> T read(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw new AuditUnavailableException("audit returned HTTP " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new AuditUnavailableException("audit request failed (" + e.getClass().getSimpleName() + ")");
        } catch (IllegalArgumentException e) {
            throw new AuditUnavailableException("invalid audit milestone payload");
        }
    }

    private static AuditedMilestone parseMilestone(JsonNode record, String contractId, String eventType) {
        JsonNode content = record.path("content");
        if (!contractId.equals(text(record, "subjectId")) || !"CONTRACT".equals(text(record, "subjectType"))
                || !SOURCE_TYPE.equals(text(record, "sourceType"))
                || !contractId.equals(text(content, "contractId"))) {
            throw new AuditUnavailableException("audit record does not match the requested contract and source type");
        }
        String milestoneId = uuid(content, "milestoneId").toString();
        UUID sourceEventId = uuid(record, "sourceEventId");
        UUID correlationId = record.path("correlationId").isNull()
                ? sourceEventId : uuid(record, "correlationId");
        String recordId = text(record, "recordId");

        if ("milestone.settled".equals(eventType)) {
            return new AuditedMilestone(recordId, sourceEventId, correlationId, milestoneId, null,
                    settlementAmounts(content));
        }

        String decisionId = content.has("remedyDecisionId")
                ? uuid(content, "remedyDecisionId").toString() : projectedPenaltyDecision(content);
        BigDecimal penalty = money(content, content.has("penaltyAmount") ? "penaltyAmount" : "seizedAmount");
        return new AuditedMilestone(recordId, sourceEventId, correlationId, milestoneId, decisionId,
                Map.of(CONTRACTUAL_PENALTY, penalty));
    }

    private static Map<EntryType, BigDecimal> settlementAmounts(JsonNode content) {
        if (content.has("lockedAmount")) {
            BigDecimal actual = money(content, "actualAmount");
            BigDecimal refund = money(content, "lockedAmount").subtract(actual);
            if (refund.signum() < 0) {
                throw new AuditUnavailableException("settlement actualAmount exceeds lockedAmount");
            }
            return Map.of(RELEASE_TO_SELLER, actual, REFUND_TO_BUYER, refund);
        }

        // The frozen API projection carries the refund as explicit money legs.
        BigDecimal refund = ZERO;
        for (JsonNode leg : legs(content, "refundLegs")) {
            if (REFUND_TO_BUYER.name().equals(text(leg, "entryType"))
                    && "MILESTONE_PAYMENT".equals(text(leg, "fundType"))) {
                refund = refund.add(money(leg, "amount"));
            }
        }
        return Map.of(RELEASE_TO_SELLER, money(content, "settledAmount"), REFUND_TO_BUYER, refund);
    }

    private static String projectedPenaltyDecision(JsonNode content) {
        String decisionId = null;
        for (String field : List.of("releaseLegs", "refundLegs")) {
            for (JsonNode leg : legs(content, field)) {
                if (CONTRACTUAL_PENALTY.name().equals(text(leg, "entryType"))) {
                    String legDecisionId = uuid(leg, "remedyDecisionId").toString();
                    if (decisionId != null && !decisionId.equals(legDecisionId)) {
                        throw new AuditUnavailableException("projected penalty has multiple remedy decisions");
                    }
                    decisionId = legDecisionId;
                }
            }
        }
        if (decisionId == null) {
            throw new AuditUnavailableException("projected penalty is missing its remedy decision");
        }
        return decisionId;
    }

    private static JsonNode legs(JsonNode content, String field) {
        JsonNode items = content.path(field);
        if (!items.isArray()) {
            throw new AuditUnavailableException("expected audit array " + field);
        }
        return items;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw new AuditUnavailableException("missing or invalid audit field " + field);
        }
        return value.textValue();
    }

    private static UUID uuid(JsonNode node, String field) {
        return UUID.fromString(text(node, field));
    }

    private static BigDecimal money(JsonNode node, String field) {
        String value = text(node, field);
        if (!value.matches("[0-9]{1,16}\\.[0-9]{2}")) {
            throw new AuditUnavailableException("invalid audit money field " + field);
        }
        return new BigDecimal(value);
    }
}
