package com.agricontract.rfq.infrastructure.persistence;

import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.application.port.IntroductionStore;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIntroductionStore implements IntroductionStore {

    private final JdbcTemplate jdbc;

    public JdbcIntroductionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** INSERT IGNORE on UNIQUE (rfq_id, seller_organization_id): a concurrent second introduction writes nothing. */
    @Override
    public boolean tryInsert(Introduction i) {
        return jdbc.update("""
                INSERT IGNORE INTO rfq_introduction (introduction_id, rfq_id, rfq_version, seller_organization_id,
                                                     listing_id, score, introduced_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                i.introductionId().toString(), i.rfqId().toString(), i.rfqVersion(),
                i.sellerOrganizationId().toString(), i.listingId().toString(), i.score(),
                JdbcRfqRepository.ts(i.occurredAt())) == 1;
    }

    @Override
    public Set<UUID> introducedSellers(UUID rfqId) {
        Set<UUID> sellers = new HashSet<>();
        jdbc.queryForList("SELECT seller_organization_id FROM rfq_introduction WHERE rfq_id = ?", String.class,
                rfqId.toString()).forEach(id -> sellers.add(UUID.fromString(id)));
        return sellers;
    }

    @Override
    public Map<UUID, UUID> introducedListings(UUID rfqId) {
        Map<UUID, UUID> listings = new HashMap<>();
        jdbc.query("SELECT listing_id, introduction_id FROM rfq_introduction WHERE rfq_id = ?",
                rs -> {
                    listings.put(UUID.fromString(rs.getString("listing_id")),
                            UUID.fromString(rs.getString("introduction_id")));
                }, rfqId.toString());
        return listings;
    }
}
