package com.agricontract.rfq.infrastructure.persistence;

import com.agricontract.rfq.application.dto.SellerReputation;
import com.agricontract.rfq.application.dto.StoredMatch;
import com.agricontract.rfq.application.port.MatchStore;
import com.agricontract.rfq.domain.matching.Criterion;
import com.agricontract.rfq.domain.matching.CriterionScore;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.MatchScore;
import com.agricontract.rfq.domain.matching.QualitySpec;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * rfq_match. The listing and the criteria are stored as scored (JSON, numbers as strings so no decimal is lost);
 * results are read back highest score first, then by listingId so pages are stable.
 */
@Repository
public class JdbcMatchStore implements MatchStore {

    private static final String SELECT = """
            SELECT listing_id, listing_version_token, seller_organization_id, score, criteria, listing,
                   seller_reputation_score, seller_reputation_locked
              FROM rfq_match WHERE rfq_id = ? AND rfq_version = ?
             ORDER BY score DESC, listing_id""";

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ObjectMapper json = new ObjectMapper();

    public JdbcMatchStore(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public void replaceAll(UUID rfqId, int rfqVersion, List<StoredMatch> matches) {
        jdbc.update("DELETE FROM rfq_match WHERE rfq_id = ? AND rfq_version = ?", rfqId.toString(), rfqVersion);
        matches.forEach(match -> insert(rfqId, rfqVersion, match));
        jdbc.update("UPDATE rfq SET matched_version = GREATEST(matched_version, ?) WHERE rfq_id = ?", rfqVersion,
                rfqId.toString());
    }

    @Override
    public void replaceListings(UUID rfqId, int rfqVersion, Collection<UUID> listingIds, List<StoredMatch> passing) {
        for (UUID listingId : listingIds) {
            jdbc.update("DELETE FROM rfq_match WHERE rfq_id = ? AND rfq_version = ? AND listing_id = ?",
                    rfqId.toString(), rfqVersion, listingId.toString());
        }
        passing.forEach(match -> insert(rfqId, rfqVersion, match));
    }

    @Override
    public int matchedVersion(UUID rfqId) {
        List<Integer> found = jdbc.queryForList("SELECT matched_version FROM rfq WHERE rfq_id = ?", Integer.class,
                rfqId.toString());
        return found.isEmpty() ? 0 : found.getFirst();
    }

    @Override
    public List<StoredMatch> page(UUID rfqId, int rfqVersion, int page, int size) {
        return jdbc.query(SELECT + " LIMIT ? OFFSET ?", (rs, row) -> map(rs), rfqId.toString(), rfqVersion, size,
                (long) page * size);
    }

    @Override
    public List<StoredMatch> all(UUID rfqId, int rfqVersion) {
        return jdbc.query(SELECT, (rs, row) -> map(rs), rfqId.toString(), rfqVersion);
    }

    @Override
    public long count(UUID rfqId, int rfqVersion) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM rfq_match WHERE rfq_id = ? AND rfq_version = ?",
                Long.class, rfqId.toString(), rfqVersion);
        return count == null ? 0 : count;
    }

    @Override
    public List<UUID> staleOpenRfqIds(int limit) {
        return jdbc.queryForList("""
                SELECT rfq_id FROM rfq WHERE status = 'OPEN' AND matched_version < version
                 ORDER BY updated_at LIMIT ?""", String.class, limit).stream().map(UUID::fromString).toList();
    }

    private void insert(UUID rfqId, int rfqVersion, StoredMatch match) {
        ListingCandidate l = match.listing();
        SellerReputation reputation = match.reputation();
        jdbc.update("""
                INSERT INTO rfq_match (rfq_id, rfq_version, listing_id, listing_version_token, seller_organization_id,
                                       score, criteria, listing, seller_reputation_score, seller_reputation_locked,
                                       scored_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                rfqId.toString(), rfqVersion, l.listingId().toString(), l.listingVersionToken(),
                l.sellerOrganizationId().toString(), match.score().total(), criteriaJson(match.score()),
                listingJson(l), reputation == null ? null : reputation.score(),
                reputation != null && reputation.locked(), JdbcRfqRepository.ts(clock.instant()));
    }

    private String criteriaJson(MatchScore score) {
        ArrayNode array = json.createArrayNode();
        for (CriterionScore c : score.criteria()) {
            array.addObject().put("criterion", c.criterion().name()).put("points", c.points().toPlainString())
                    .put("detail", c.detail());
        }
        return array.toString();
    }

    private String listingJson(ListingCandidate l) {
        ObjectNode node = json.createObjectNode();
        if (l.qualitySpec() != null) {
            node.putObject("qualitySpec")
                    .put("moisturePercent", l.qualitySpec().moisturePercent().toPlainString())
                    .put("foreignMatterPercent", l.qualitySpec().foreignMatterPercent().toPlainString())
                    .put("blackBrokenBeansPercent", l.qualitySpec().blackBrokenBeansPercent().toPlainString());
        }
        node.put("askingUnitPrice", l.askingUnitPrice().toPlainString())
                .put("quantityAvailable", l.quantityAvailable().toPlainString())
                .put("minOrderQuantity", l.minOrderQuantity().toPlainString())
                .put("estimatedAvailabilityDate", l.estimatedAvailabilityDate() == null ? null
                        : l.estimatedAvailabilityDate().toString())
                .put("eudrStatus", l.eudrStatus())
                .put("productName", l.productName())
                .put("coverImageUrl", l.coverImageUrl());
        ArrayNode provinces = node.putArray("plotProvinceCodes");
        l.plotProvinceCodes().forEach(provinces::add);
        return node.toString();
    }

    private StoredMatch map(ResultSet rs) throws SQLException {
        try {
            JsonNode listing = json.readTree(rs.getString("listing"));
            JsonNode spec = listing.get("qualitySpec");
            List<String> provinces = new ArrayList<>();
            listing.get("plotProvinceCodes").forEach(code -> provinces.add(code.asText()));
            ListingCandidate candidate = new ListingCandidate(UUID.fromString(rs.getString("listing_id")),
                    rs.getString("listing_version_token"), UUID.fromString(rs.getString("seller_organization_id")),
                    spec == null ? null : new QualitySpec(decimal(spec, "moisturePercent"),
                            decimal(spec, "foreignMatterPercent"), decimal(spec, "blackBrokenBeansPercent")),
                    decimal(listing, "askingUnitPrice"), decimal(listing, "quantityAvailable"),
                    decimal(listing, "minOrderQuantity"),
                    listing.get("estimatedAvailabilityDate").isNull() ? null
                            : LocalDate.parse(listing.get("estimatedAvailabilityDate").asText()),
                    provinces, listing.get("eudrStatus").asText(), textOrNull(listing, "productName"),
                    textOrNull(listing, "coverImageUrl"));
            List<CriterionScore> criteria = new ArrayList<>();
            for (JsonNode c : json.readTree(rs.getString("criteria"))) {
                criteria.add(new CriterionScore(Criterion.valueOf(c.get("criterion").asText()),
                        new BigDecimal(c.get("points").asText()), c.get("detail").asText()));
            }
            int reputationScore = rs.getInt("seller_reputation_score");
            Integer score = rs.wasNull() ? null : reputationScore;
            return new StoredMatch(candidate, new MatchScore(rs.getBigDecimal("score"), criteria),
                    new SellerReputation(score, rs.getBoolean("seller_reputation_locked")));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored match is not valid JSON", e);
        }
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return new BigDecimal(node.get(field).asText());
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
