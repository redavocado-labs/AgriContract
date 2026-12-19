package com.agricontract.rfq.infrastructure.persistence;

import com.agricontract.rfq.domain.model.CloseReason;
import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqStatus;
import com.agricontract.rfq.domain.model.RfqTerms;
import com.agricontract.rfq.domain.repository.RfqRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRfqRepository implements RfqRepository {

    private static final TypeReference<List<String>> CODES = new TypeReference<>() { };
    private static final String SELECT = """
            SELECT r.rfq_id, r.buyer_organization_id, r.created_by_user_id, r.copied_from_rfq_id, r.status,
                   r.close_reason, r.version, r.created_at, r.published_at, r.expires_at, r.updated_at, r.closed_at,
                   v.coffee_type, v.max_moisture_percent, v.max_foreign_matter_percent,
                   v.max_black_broken_beans_percent, v.quantity_kg, v.price_ceiling, v.source_province_codes,
                   v.need_by_date, v.require_eudr_pass, v.note
              FROM rfq r JOIN rfq_version v ON v.rfq_id = r.rfq_id AND v.version = r.version
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();
    private final RowMapper<Rfq> mapper = this::map;

    public JdbcRfqRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Rfq> findById(UUID rfqId) {
        return jdbc.query(SELECT + " WHERE r.rfq_id = ?", mapper, rfqId.toString()).stream().findFirst();
    }

    @Override
    public Optional<Rfq> lockById(UUID rfqId) {
        return jdbc.query(SELECT + " WHERE r.rfq_id = ? FOR UPDATE", mapper, rfqId.toString()).stream().findFirst();
    }

    @Override
    public void insert(Rfq rfq) {
        jdbc.update("""
                INSERT INTO rfq (rfq_id, buyer_organization_id, created_by_user_id, copied_from_rfq_id, status,
                                 close_reason, version, coffee_type, created_at, published_at, expires_at, updated_at,
                                 closed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                rfq.rfqId().toString(), rfq.buyerOrganizationId().toString(), rfq.createdByUserId().toString(),
                text(rfq.copiedFromRfqId()), rfq.status().name(), rfq.closeReason() == null ? null
                        : rfq.closeReason().name(), rfq.version(), rfq.terms().coffeeType().name(),
                ts(rfq.createdAt()), ts(rfq.publishedAt()), ts(rfq.expiresAt()), ts(rfq.updatedAt()),
                ts(rfq.closedAt()));
        insertVersion(rfq);
    }

    @Override
    public void update(Rfq rfq, boolean newVersion) {
        jdbc.update("""
                UPDATE rfq SET status = ?, close_reason = ?, version = ?, published_at = ?, expires_at = ?,
                               updated_at = ?, closed_at = ?
                 WHERE rfq_id = ?""",
                rfq.status().name(), rfq.closeReason() == null ? null : rfq.closeReason().name(), rfq.version(),
                ts(rfq.publishedAt()), ts(rfq.expiresAt()), ts(rfq.updatedAt()), ts(rfq.closedAt()),
                rfq.rfqId().toString());
        if (newVersion) {
            insertVersion(rfq);
        } else {
            jdbc.update("DELETE FROM rfq_version WHERE rfq_id = ? AND version = ?", rfq.rfqId().toString(),
                    rfq.version());
            insertVersion(rfq);
        }
    }

    @Override
    public void delete(UUID rfqId) {
        jdbc.update("DELETE FROM rfq WHERE rfq_id = ?", rfqId.toString());
    }

    @Override
    public void lockOrganization(UUID organizationId) {
        jdbc.update("INSERT IGNORE INTO rfq_organization_lock (organization_id) VALUES (?)", organizationId.toString());
        jdbc.queryForList("SELECT organization_id FROM rfq_organization_lock WHERE organization_id = ? FOR UPDATE",
                organizationId.toString());
    }

    @Override
    public int countOpen(UUID organizationId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM rfq WHERE buyer_organization_id = ? AND status = 'OPEN'", Integer.class,
                organizationId.toString());
        return count == null ? 0 : count;
    }

    @Override
    public List<Rfq> findByOrganization(UUID organizationId, RfqStatus status, int page, int size) {
        List<Object> args = new ArrayList<>(List.of(organizationId.toString()));
        String filter = "";
        if (status != null) {
            filter = " AND r.status = ?";
            args.add(status.name());
        }
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(SELECT + " WHERE r.buyer_organization_id = ?" + filter
                + " ORDER BY r.created_at DESC, r.rfq_id LIMIT ? OFFSET ?", mapper, args.toArray());
    }

    @Override
    public long countByOrganization(UUID organizationId, RfqStatus status) {
        Long count = status == null
                ? jdbc.queryForObject("SELECT COUNT(*) FROM rfq WHERE buyer_organization_id = ?", Long.class,
                        organizationId.toString())
                : jdbc.queryForObject("SELECT COUNT(*) FROM rfq WHERE buyer_organization_id = ? AND status = ?",
                        Long.class, organizationId.toString(), status.name());
        return count == null ? 0 : count;
    }

    @Override
    public List<UUID> findOpenIds(CoffeeType coffeeType) {
        return jdbc.queryForList("SELECT rfq_id FROM rfq WHERE status = 'OPEN' AND coffee_type = ? ORDER BY rfq_id",
                String.class, coffeeType.name()).stream().map(UUID::fromString).toList();
    }

    @Override
    public List<UUID> findExpiredOpenIds(Instant now, int limit) {
        return jdbc.queryForList("""
                SELECT rfq_id FROM rfq WHERE status = 'OPEN' AND expires_at <= ? ORDER BY expires_at LIMIT ?""",
                String.class, ts(now), limit).stream().map(UUID::fromString).toList();
    }

    private void insertVersion(Rfq rfq) {
        RfqTerms t = rfq.terms();
        jdbc.update("""
                INSERT INTO rfq_version (rfq_id, version, coffee_type, max_moisture_percent,
                                         max_foreign_matter_percent, max_black_broken_beans_percent, quantity_kg,
                                         price_ceiling, source_province_codes, need_by_date, require_eudr_pass, note,
                                         created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                rfq.rfqId().toString(), rfq.version(), t.coffeeType().name(), t.maxMoisturePercent(),
                t.maxForeignMatterPercent(), t.maxBlackBrokenBeansPercent(), t.quantityKg(), t.priceCeiling(),
                write(t.sourceProvinceCodes()), t.needByDate(), t.requireEudrPass(), t.note(),
                ts(rfq.updatedAt() != null ? rfq.updatedAt() : rfq.createdAt()));
    }

    private Rfq map(ResultSet rs, int row) throws SQLException {
        RfqTerms terms = new RfqTerms(CoffeeType.valueOf(rs.getString("coffee_type")),
                rs.getBigDecimal("max_moisture_percent"), rs.getBigDecimal("max_foreign_matter_percent"),
                rs.getBigDecimal("max_black_broken_beans_percent"), rs.getBigDecimal("quantity_kg"),
                rs.getBigDecimal("price_ceiling"), read(rs.getString("source_province_codes")),
                rs.getObject("need_by_date", java.time.LocalDate.class), rs.getBoolean("require_eudr_pass"),
                rs.getString("note"));
        String closeReason = rs.getString("close_reason");
        return Rfq.restore(UUID.fromString(rs.getString("rfq_id")),
                UUID.fromString(rs.getString("buyer_organization_id")),
                UUID.fromString(rs.getString("created_by_user_id")), uuid(rs.getString("copied_from_rfq_id")),
                instant(rs.getTimestamp("created_at")), terms, RfqStatus.valueOf(rs.getString("status")),
                closeReason == null ? null : CloseReason.valueOf(closeReason), rs.getInt("version"),
                instant(rs.getTimestamp("published_at")), instant(rs.getTimestamp("expires_at")),
                instant(rs.getTimestamp("updated_at")), instant(rs.getTimestamp("closed_at")));
    }

    private String write(List<String> codes) {
        try {
            return json.writeValueAsString(codes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Province codes could not be written", e);
        }
    }

    private List<String> read(String codes) {
        try {
            return json.readValue(codes, CODES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored province codes are not valid JSON", e);
        }
    }

    static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }

    private static UUID uuid(String text) {
        return text == null ? null : UUID.fromString(text);
    }
}
