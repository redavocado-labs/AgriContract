package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.repository.MarketplaceStatsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class MarketplaceStatsRepositoryImpl implements MarketplaceStatsRepository {

    // a buyer can reserve from it now: the searchListings set
    private static final String OPEN = "l.status IN ('AVAILABLE', 'PARTIALLY_COMMITTED') AND l.suspended_at IS NULL";

    private final JdbcTemplate jdbcTemplate;

    @Override
    public Counts counts() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) AS listings, COUNT(DISTINCT l.seller_id) AS sellers,
                       (SELECT COUNT(DISTINCT p.declared_province)
                        FROM listings l
                        JOIN listing_plot lp ON lp.listing_id = l.listing_id
                        JOIN plot_registry_entry p ON p.registry_entry_id = lp.source_registry_entry_id
                        WHERE %s) AS provinces
                FROM listings l
                WHERE %s
                """.formatted(OPEN, OPEN),
                (rs, i) -> new Counts(rs.getLong("listings"), rs.getLong("sellers"), rs.getLong("provinces")));
    }

    @Override
    public List<String> productNamesContaining(String text, int limit) {
        return distinctContaining("l.product_name", text, limit);
    }

    @Override
    public List<String> regionsContaining(String text, int limit) {
        return distinctContaining("l.region_text", text, limit);
    }

    @Override
    public List<String> sellerOrganizationsContaining(String text, int limit) {
        return distinctContaining("l.seller_org_name", text, limit);
    }

    // column is one of the three constants above, never caller input
    private List<String> distinctContaining(String column, String text, int limit) {
        return jdbcTemplate.queryForList("""
                SELECT DISTINCT %1$s FROM listings l
                WHERE %2$s AND %1$s IS NOT NULL AND LOWER(%1$s) LIKE ? ESCAPE '!'
                ORDER BY %1$s
                LIMIT ?
                """.formatted(column, OPEN), String.class, LikePatterns.contains(text), limit);
    }
}
