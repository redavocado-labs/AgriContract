package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.dto.Level2Operations.*;
import com.agricontract.inspection.application.port.Level2OrganisationIdempotency;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;

/** Codec and durable storage for the existing V11 identity, fingerprint and response format. */
public final class JdbcLevel2OrganisationIdempotency implements Level2OrganisationIdempotency {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    public JdbcLevel2OrganisationIdempotency(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public String fingerprint(String operation, Write command) {
        var body = new TreeMap<String,Object>();
        if (command instanceof Create c) {
            body.put("name",c.name()); body.put("requestEmail",c.requestEmail());
            body.put("certificateNumber",c.certificateNumber()); body.put("lookupSource",c.lookupSource());
            if (c.note() != null) body.put("note",c.note());
        } else if (command instanceof Update c) {
            field(body,"requestEmail",c.requestEmail()); field(body,"certificateNumber",c.certificateNumber());
            field(body,"lookupSource",c.lookupSource()); field(body,"note",c.note()); field(body,"active",c.active());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                    (operation + "\n" + json.writeValueAsString(body)).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException | JsonProcessingException failure) { throw new IllegalStateException(failure); }
    }
    private void field(TreeMap<String,Object> body, String name, Change<?> field) {
        if (field.present()) body.put(name,field.value());
    }
    @Override public Claim claim(String actor, String key, String hash) {
        jdbc.update("INSERT IGNORE INTO level2_allowlist_idempotency (actor_id,idempotency_key,request_hash) VALUES (?,?,?)",actor,key,hash);
        return jdbc.queryForObject("SELECT request_hash,response_json FROM level2_allowlist_idempotency WHERE actor_id=? AND idempotency_key=? FOR UPDATE",
                (row,index) -> {
                    String response = row.getString("response_json");
                    try { return new Claim(row.getString("request_hash"), response == null ? null : json.readValue(response,Organisation.class)); }
                    catch (JsonProcessingException failure) { throw new IllegalStateException(failure); }
                },actor,key);
    }
    @Override public void complete(String actor, String key, Organisation response) {
        try { jdbc.update("UPDATE level2_allowlist_idempotency SET response_json=? WHERE actor_id=? AND idempotency_key=?",json.writeValueAsString(response),actor,key); }
        catch (JsonProcessingException failure) { throw new IllegalStateException(failure); }
    }
}
