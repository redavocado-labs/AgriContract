package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.port.TransactionRunner;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class Level2Controller {
    private static final String ORGANISATIONS = "/api/v1/inspections/level2-organisations";
    private static final Set<String> SOURCES = Set.of("BOA_VIAS", "IAF_CERTSEARCH", "ILAC");
    private static final Set<String> STATUSES = Set.of("REQUESTED", "CASE_ID_CONFIRMED", "REPORT_UNDER_REVIEW", "CONFIRMED");
    private final JdbcTemplate jdbc;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final ObjectMapper json = new ObjectMapper();
    public Level2Controller(JdbcTemplate jdbc, TransactionRunner transactions, Clock clock) {
        this.jdbc = jdbc; this.transactions = transactions; this.clock = clock;
    }

    @GetMapping(ORGANISATIONS)
    public List<Map<String,Object>> listLevel2Organisations() {
        var auth = authenticated();
        boolean admin = role(auth, "ADMIN");
        return jdbc.query("SELECT * FROM level2_inspector_allowlist" + (admin ? "" : " WHERE active=TRUE") + " ORDER BY name",
                (row, index) -> organisation(row, admin));
    }

    @PostMapping(ORGANISATIONS) @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> createLevel2Organisation(@RequestHeader("Idempotency-Key") String key,
            @RequestBody Map<String,Object> body) {
        requireRole("ADMIN");
        validateOrganisation(body, true);
        return idempotent(key, "create", body, () -> {
            String id = UUID.randomUUID().toString();
            try {
                jdbc.update("""
                        INSERT INTO level2_inspector_allowlist
                        (organisation_id,name,request_email,certificate_number,lookup_source,note,active,added_at)
                        VALUES (?,?,?,?,?,?,TRUE,?)
                        """, id, ((String) body.get("name")).strip(), body.get("requestEmail"), body.get("certificateNumber"),
                        body.get("lookupSource"), body.get("note"), Timestamp.from(clock.instant()));
            } catch (DuplicateKeyException duplicate) { throw error(409, "LEVEL2_ORG_EXISTS"); }
            return findOrganisation(id);
        });
    }

    @PatchMapping(ORGANISATIONS + "/{organisationId}")
    public Map<String,Object> updateLevel2Organisation(@PathVariable String organisationId,
            @RequestHeader("Idempotency-Key") String key, @RequestBody Map<String,Object> body) {
        requireRole("ADMIN"); id(organisationId); validateOrganisation(body, false);
        return idempotent(key, "update:" + organisationId, body, () -> {
            var rows = jdbc.queryForList("SELECT organisation_id FROM level2_inspector_allowlist WHERE organisation_id=? FOR UPDATE", organisationId);
            if (rows.isEmpty()) throw error(404, "LEVEL2_ORG_NOT_FOUND");
            Map<String,String> columns = Map.of("requestEmail", "request_email", "certificateNumber", "certificate_number",
                    "lookupSource", "lookup_source", "note", "note", "active", "active");
            body.forEach((field, value) -> jdbc.update("UPDATE level2_inspector_allowlist SET " + columns.get(field) + "=? WHERE organisation_id=?", value, organisationId));
            return findOrganisation(organisationId);
        });
    }

    @GetMapping("/internal/v1/inspections/level2-organisations/active")
    public Map<String,Object> getActiveLevel2Organisation(@RequestParam String name) {
        if (name.isBlank() || name.strip().length() > 255) throw error(400, "VALIDATION_ERROR");
        var rows = jdbc.query("SELECT organisation_id,name FROM level2_inspector_allowlist WHERE name=? AND active=TRUE",
                (row, index) -> Map.<String,Object>of("organisationId", row.getString("organisation_id"), "name", row.getString("name")), name.strip());
        if (rows.isEmpty()) throw error(404, "LEVEL2_ORG_NOT_ALLOWED");
        return rows.getFirst();
    }

    @GetMapping("/api/v1/inspections/{contractId}/milestones/{milestoneId}/level2")
    public Map<String,Object> getLevel2InspectionStatus(@PathVariable String contractId, @PathVariable String milestoneId) {
        var auth = authenticated(); id(contractId); id(milestoneId);
        boolean staff = role(auth, "ARBITRATOR") || role(auth, "OPERATOR");
        if (!staff && !role(auth, "BUYER") && !role(auth, "SELLER")) throw error(403, "FORBIDDEN");
        var rows = jdbc.queryForList("SELECT * FROM level2_inspection_commission WHERE contract_id=? AND milestone_id=? ORDER BY requested_at DESC,commission_id DESC LIMIT 1", contractId, milestoneId);
        if (rows.isEmpty()) throw error(staff ? 404 : 403, staff ? "LEVEL2_COMMISSION_NOT_FOUND" : "FORBIDDEN");
        var row = rows.getFirst();
        boolean party = (role(auth, "BUYER") && auth.getName().equals(row.get("buyer_id")))
                || (role(auth, "SELLER") && auth.getName().equals(row.get("seller_id")));
        if (!staff && !party) throw error(403, "FORBIDDEN");
        var result = commission(row, false);
        result.put("confirmedAt", timestamp(row.get("confirmed_at")));
        return result;
    }

    @GetMapping("/api/v1/admin/inspections/level2/commissions")
    public List<Map<String,Object>> listLevel2Commissions(@RequestParam(required=false) String status) {
        requireRole("OPERATOR");
        if (status != null && !STATUSES.contains(status)) throw error(400, "VALIDATION_ERROR");
        var rows = status == null ? jdbc.queryForList("SELECT * FROM level2_inspection_commission ORDER BY requested_at DESC,commission_id DESC")
                : jdbc.queryForList("SELECT * FROM level2_inspection_commission WHERE status=? ORDER BY requested_at DESC,commission_id DESC", status);
        return rows.stream().map(row -> commission(row, true)).toList();
    }

    private Map<String,Object> commission(Map<String,Object> row, boolean listing) {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("commissionId", row.get("commission_id"));
        if (listing) { result.put("contractId", row.get("contract_id")); result.put("milestoneId", row.get("milestone_id")); }
        result.put("org", row.get("org")); result.put("status", row.get("status"));
        result.put("requestedAt", timestamp(row.get("requested_at"))); result.put("reportDueAt", timestamp(row.get("report_due_at")));
        result.put("caseId", row.get("intake_case_id"));
        return result;
    }
    private static String timestamp(Object value) {
        if (value == null) return null;
        if (value instanceof Timestamp ts) return ts.toInstant().toString();
        if (value instanceof java.time.LocalDateTime dt) return dt.toInstant(java.time.ZoneOffset.UTC).toString();
        throw new IllegalStateException("Unexpected database timestamp");
    }
    private Map<String,Object> organisation(ResultSet row, boolean admin) throws SQLException {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("organisationId", row.getString("organisation_id")); result.put("name", row.getString("name"));
        result.put("active", row.getBoolean("active")); result.put("addedAt", row.getTimestamp("added_at").toInstant().toString());
        result.put("requestEmail", admin ? row.getString("request_email") : null);
        result.put("certificateNumber", admin ? row.getString("certificate_number") : null);
        result.put("lookupSource", admin ? row.getString("lookup_source") : null);
        result.put("note", admin ? row.getString("note") : null);
        return result;
    }
    private Map<String,Object> findOrganisation(String id) {
        return jdbc.query("SELECT * FROM level2_inspector_allowlist WHERE organisation_id=?", (row, index) -> organisation(row, true), id).getFirst();
    }
    private Map<String,Object> idempotent(String key, String operation, Map<String,Object> body,
            java.util.function.Supplier<Map<String,Object>> action) {
        if (key.isBlank() || key.length() > 255) throw error(400, "VALIDATION_ERROR");
        String actor = authenticated().getName();
        if (actor.length() > 255) throw error(403, "FORBIDDEN");
        return transactions.inTransaction(() -> {
            String hash;
            try {
                hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                        (operation + "\n" + json.writeValueAsString(new TreeMap<>(body))).getBytes(StandardCharsets.UTF_8)));
            } catch (Exception failure) { throw new IllegalStateException(failure); }
            jdbc.update("INSERT IGNORE INTO level2_allowlist_idempotency (actor_id,idempotency_key,request_hash) VALUES (?,?,?)", actor, key, hash);
            var saved = jdbc.queryForMap("SELECT request_hash,response_json FROM level2_allowlist_idempotency WHERE actor_id=? AND idempotency_key=? FOR UPDATE", actor, key);
            if (!hash.equals(saved.get("request_hash"))) throw error(409, "IDEMPOTENCY_KEY_REUSED");
            try {
                if (saved.get("response_json") != null) return json.readValue(saved.get("response_json").toString(), new TypeReference<Map<String,Object>>() {});
                var result = action.get();
                jdbc.update("UPDATE level2_allowlist_idempotency SET response_json=? WHERE actor_id=? AND idempotency_key=?", json.writeValueAsString(result), actor, key);
                return result;
            } catch (com.fasterxml.jackson.core.JsonProcessingException failure) { throw new IllegalStateException(failure); }
        });
    }
    private void validateOrganisation(Map<String,Object> body, boolean create) {
        Set<String> allowed = create ? Set.of("name", "requestEmail", "certificateNumber", "lookupSource", "note")
                : Set.of("requestEmail", "certificateNumber", "lookupSource", "note", "active");
        if (body == null || body.isEmpty() || !allowed.containsAll(body.keySet())
                || (create && !body.keySet().containsAll(Set.of("name", "requestEmail", "certificateNumber", "lookupSource")))) throw error(400, "VALIDATION_ERROR");
        for (var field : body.entrySet()) {
            String k = field.getKey(); Object v = field.getValue();
            boolean valid = switch (k) {
                case "name" -> v instanceof String s && !s.isBlank() && s.length() <= 255;
                case "requestEmail" -> v instanceof String s && s.length() <= 254 && s.matches("^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@"
                            + "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$");
                case "certificateNumber" -> v instanceof String s && !s.isBlank() && s.length() <= 100;
                case "lookupSource" -> v instanceof String s && SOURCES.contains(s);
                case "note" -> (!create && v == null) || v instanceof String s && s.length() <= 1000;
                case "active" -> v instanceof Boolean;
                default -> false;
            };
            if (!valid) throw error(400, "VALIDATION_ERROR");
        }
    }
    private static Authentication authenticated() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) throw error(401, "UNAUTHORIZED");
        return auth;
    }
    private static boolean role(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
    private static void requireRole(String role) { if (!role(authenticated(), role)) throw error(403, "FORBIDDEN"); }
    private static void id(String value) {
        try { if (!UUID.fromString(value).toString().equalsIgnoreCase(value)) throw new IllegalArgumentException(); }
        catch (IllegalArgumentException failure) { throw error(400, "VALIDATION_ERROR"); }
    }
    private static ResponseStatusException error(int status, String code) { return new ResponseStatusException(HttpStatus.valueOf(status), code); }
}
