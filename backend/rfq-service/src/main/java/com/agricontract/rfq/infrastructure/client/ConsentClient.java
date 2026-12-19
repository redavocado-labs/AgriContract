package com.agricontract.rfq.infrastructure.client;

import com.agricontract.rfq.application.dto.ConsentCheck;
import com.agricontract.rfq.application.port.ConsentPort;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * user-service checkConsentInternal. Fail-closed (golden-flow-api): no answer, a short answer or an answer that does
 * not echo each check is "not granted" for every check.
 */
public class ConsentClient implements ConsentPort {

    private static final Logger LOG = LoggerFactory.getLogger(ConsentClient.class);

    private final InternalHttp http;

    public ConsentClient(InternalHttp http) {
        this.http = http;
    }

    @Override
    public List<Boolean> granted(List<ConsentCheck> checks) {
        try {
            List<Map<String, String>> body = checks.stream()
                    .map(c -> Map.of("code", c.code(), "scopeType", c.scopeType(), "scopeId", c.scopeId())).toList();
            JsonNode answer = http.post("/internal/v1/consents/checks", Map.of("checks", body));
            if (!answer.isArray() || answer.size() != checks.size()) {
                return denied(checks, "INVALID_RESPONSE");
            }
            List<Boolean> granted = new ArrayList<>();
            for (int i = 0; i < checks.size(); i++) {
                JsonNode item = answer.get(i);
                ConsentCheck check = checks.get(i);
                if (!check.code().equals(item.path("code").asText())
                        || !check.scopeType().equals(item.path("scopeType").asText())
                        || !check.scopeId().equalsIgnoreCase(item.path("scopeId").asText())
                        || !item.path("granted").isBoolean()) {
                    return denied(checks, "IDENTITY_MISMATCH");
                }
                granted.add(item.get("granted").asBoolean());
            }
            return granted;
        } catch (RuntimeException e) {
            return denied(checks, e.getClass().getSimpleName());
        }
    }

    private static List<Boolean> denied(List<ConsentCheck> checks, String category) {
        LOG.warn("event=consent_check_failed checks={} category={}", checks.size(), category);
        return Collections.nCopies(checks.size(), false);
    }
}
