package com.agricontract.rfq.infrastructure.client;

import com.agricontract.rfq.application.dto.SellerReputation;
import com.agricontract.rfq.application.port.SellerReputationPort;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * reputation-service getPublicReputationSummaries with organizationIds (D132, planned). A request by organizationIds
 * gets items keyed by organizationId (answer to Q3 on #947), so an item is matched by organizationId only. Batches of
 * 100; any missing or foreign item fails the whole lookup (the lock is a hard filter).
 */
public class ReputationClient implements SellerReputationPort {

    static final int MAX_BATCH = 100;

    private final InternalHttp http;

    public ReputationClient(InternalHttp http) {
        this.http = http;
    }

    @Override
    public Map<UUID, SellerReputation> lookup(Set<UUID> sellerOrganizationIds) {
        List<UUID> ids = new ArrayList<>(sellerOrganizationIds);
        Map<UUID, SellerReputation> found = new HashMap<>();
        for (int from = 0; from < ids.size(); from += MAX_BATCH) {
            List<UUID> batch = ids.subList(from, Math.min(ids.size(), from + MAX_BATCH));
            JsonNode body = http.post("/internal/v1/reputation/public-summaries",
                    Map.of("organizationIds", batch.stream().map(UUID::toString).toList()));
            if (!body.path("items").isArray()) {
                throw http.invalid();
            }
            for (JsonNode item : body.get("items")) {
                UUID id = identity(item);
                if (!batch.contains(id) || found.containsKey(id) || !item.path("locked").isBoolean()) {
                    throw http.invalid();
                }
                JsonNode score = item.get("score");
                Integer value = null;
                if (score != null && !score.isNull()) {
                    if (!score.canConvertToExactIntegral() || score.intValue() < 0 || score.intValue() > 100) {
                        throw http.invalid();
                    }
                    value = score.intValue();
                }
                found.put(id, new SellerReputation(value, item.get("locked").asBoolean()));
            }
        }
        if (found.size() != sellerOrganizationIds.size()) {
            throw http.invalid();
        }
        return found;
    }

    private UUID identity(JsonNode item) {
        JsonNode id = item.get("organizationId");
        if (id == null || !id.isTextual()) {
            throw http.invalid();
        }
        try {
            return UUID.fromString(id.asText());
        } catch (RuntimeException e) {
            throw http.invalid();
        }
    }
}
