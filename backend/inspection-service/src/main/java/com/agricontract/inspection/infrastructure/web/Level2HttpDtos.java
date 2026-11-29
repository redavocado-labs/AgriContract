package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.dto.Level2Operations;
import com.agricontract.inspection.application.dto.Level2Operations.Change;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import java.io.IOException;
import java.util.Set;

/** Frozen HTTP shapes; deserializers enforce JSON types and property presence, not business rules. */
public final class Level2HttpDtos {
    private Level2HttpDtos() { }
    @JsonDeserialize(using=CreateReader.class)
    public record OrganisationCreate(String name, String requestEmail, String certificateNumber, String lookupSource, String note) {
        Level2Operations.Create command() { return new Level2Operations.Create(name,requestEmail,certificateNumber,lookupSource,note); }
    }
    @JsonDeserialize(using=UpdateReader.class)
    public record OrganisationUpdate(Change<String> requestEmail, Change<String> certificateNumber,
                                     Change<String> lookupSource, Change<String> note, Change<Boolean> active) {
        Level2Operations.Update command() { return new Level2Operations.Update(requestEmail,certificateNumber,lookupSource,note,active); }
    }
    public record Organisation(String organisationId, String name, boolean active, String requestEmail,
                               String certificateNumber, String lookupSource, String note, String addedAt) {
        static Organisation from(Level2Operations.Organisation row) {
            return new Organisation(row.organisationId(),row.name(),row.active(),row.requestEmail(),row.certificateNumber(),row.lookupSource(),row.note(),row.addedAt().toString());
        }
    }
    public record ActiveOrganisation(String organisationId, String name) {
        static ActiveOrganisation from(Level2Operations.ActiveOrganisation row) { return new ActiveOrganisation(row.organisationId(),row.name()); }
    }
    public record InspectionStatus(String commissionId, String org, String status, String requestedAt,
                                   String reportDueAt, String caseId, String confirmedAt) {
        static InspectionStatus from(Level2Operations.CommissionDetails row) {
            return new InspectionStatus(row.commissionId(),row.org(),row.status(),row.requestedAt().toString(),row.reportDueAt().toString(),
                    row.caseId(),row.confirmedAt() == null ? null : row.confirmedAt().toString());
        }
    }
    public record Commission(String commissionId, String contractId, String milestoneId, String org,
                             String status, String requestedAt, String reportDueAt, String caseId) {
        static Commission from(Level2Operations.CommissionDetails row) {
            return new Commission(row.commissionId(),row.contractId(),row.milestoneId(),row.org(),row.status(),
                    row.requestedAt().toString(),row.reportDueAt().toString(),row.caseId());
        }
    }
    public static final class CreateReader extends StdDeserializer<OrganisationCreate> {
        public CreateReader() { super(OrganisationCreate.class); }
        @Override public OrganisationCreate deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            var body = object(parser,Set.of("name","requestEmail","certificateNumber","lookupSource","note"));
            if (body.has("note") && body.get("note").isNull()) throw invalid(parser);
            return new OrganisationCreate(text(parser,body,"name"),text(parser,body,"requestEmail"),
                    text(parser,body,"certificateNumber"),text(parser,body,"lookupSource"),text(parser,body,"note"));
        }
    }
    public static final class UpdateReader extends StdDeserializer<OrganisationUpdate> {
        public UpdateReader() { super(OrganisationUpdate.class); }
        @Override public OrganisationUpdate deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            var body = object(parser,Set.of("requestEmail","certificateNumber","lookupSource","note","active"));
            Change<Boolean> active = Change.absent();
            if (body.has("active")) {
                var value = body.get("active");
                if (!value.isNull() && !value.isBoolean()) throw invalid(parser);
                active = Change.of(value.isNull() ? null : value.booleanValue());
            }
            return new OrganisationUpdate(change(parser,body,"requestEmail"),change(parser,body,"certificateNumber"),
                    change(parser,body,"lookupSource"),change(parser,body,"note"),active);
        }
    }
    private static JsonNode object(JsonParser parser, Set<String> allowed) throws IOException {
        JsonNode body = parser.getCodec().readTree(parser);
        if (body == null || !body.isObject()) throw JsonMappingException.from(parser,"Level 2 request must be an object");
        var names = body.fieldNames();
        while (names.hasNext()) if (!allowed.contains(names.next())) throw invalid(parser);
        return body;
    }
    private static Change<String> change(JsonParser parser, JsonNode body, String name) throws IOException {
        return body.has(name) ? Change.of(text(parser,body,name)) : Change.absent();
    }
    private static String text(JsonParser parser, JsonNode body, String name) throws IOException {
        var value = body.get(name);
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw invalid(parser);
        return value.textValue();
    }
    private static JsonMappingException invalid(JsonParser parser) { return new InvalidShape(parser); }
    public static final class InvalidShape extends JsonMappingException {
        InvalidShape(JsonParser parser) { super(parser,"Invalid Level 2 request shape"); }
    }
}
