package com.agricontract.rfq.infrastructure.client;

import com.agricontract.rfq.application.dto.CandidatePage;
import com.agricontract.rfq.application.dto.CandidateQuery;
import com.agricontract.rfq.application.port.MatchCandidatePort;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.QualitySpec;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** product-service findListingMatchCandidates (MatchCandidateQuery → MatchCandidatePage). */
public class MatchCandidateClient implements MatchCandidatePort {

    private static final Pattern MONEY = Pattern.compile("^[0-9]+\\.[0-9]{2}$");
    private static final Set<String> EUDR = Set.of("PASS", "NOT_PASS", "INCONCLUSIVE", "PENDING");

    private final InternalHttp http;

    public MatchCandidateClient(InternalHttp http) {
        this.http = http;
    }

    @Override
    public CandidatePage find(CandidateQuery query) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("coffeeType", query.coffeeType());
        body.put("quantityKg", query.quantityKg());
        body.put("requireEudrPass", query.requireEudrPass());
        if (!query.listingIds().isEmpty()) {
            body.put("listingIds", query.listingIds().stream().map(UUID::toString).toList());
        }
        body.put("page", query.page());
        body.put("size", query.size());
        JsonNode page = http.post("/internal/v1/listings/match-candidates", body);
        if (!page.path("content").isArray() || !page.path("last").isBoolean()) {
            throw http.invalid();
        }
        List<ListingCandidate> content = new ArrayList<>();
        for (JsonNode item : page.get("content")) {
            content.add(candidate(item));
        }
        return new CandidatePage(content, page.get("last").asBoolean());
    }

    private ListingCandidate candidate(JsonNode c) {
        try {
            String price = c.get("askingUnitPrice").asText();
            String eudr = c.get("eudrStatus").asText();
            if (!MONEY.matcher(price).matches() || !EUDR.contains(eudr) || !c.path("plotProvinceCodes").isArray()) {
                throw http.invalid();
            }
            List<String> provinces = new ArrayList<>();
            c.get("plotProvinceCodes").forEach(p -> provinces.add(p.asText()));
            JsonNode spec = c.get("declaredQualitySpec");
            JsonNode date = c.get("estimatedAvailabilityDate");
            return new ListingCandidate(UUID.fromString(c.get("listingId").asText()),
                    c.get("listingVersionToken").asText(), UUID.fromString(c.get("sellerOrganizationId").asText()),
                    spec == null || spec.isNull() ? null : new QualitySpec(number(spec, "moisturePercent"),
                            number(spec, "foreignMatterPercent"), number(spec, "blackBrokenBeansPercent")),
                    new BigDecimal(price), number(c, "quantityAvailable"), number(c, "minOrderQuantity"),
                    date == null || date.isNull() ? null : LocalDate.parse(date.asText()), provinces, eudr,
                    text(c, "productName"), text(c, "coverImageUrl"));
        } catch (RuntimeException e) {
            if (e instanceof com.agricontract.rfq.application.exception.DependencyUnavailableException d) {
                throw d;
            }
            throw http.invalid();
        }
    }

    private BigDecimal number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber()) {
            throw http.invalid();
        }
        return value.decimalValue();
    }

    /** productName / coverImageUrl are not in MatchCandidate yet; read them if product-service sends them. */
    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
