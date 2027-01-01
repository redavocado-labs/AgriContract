package com.agricontract.audit.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.audit.application.dto.AuditIngestCommand;
import com.agricontract.audit.domain.model.CanonicalJson;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** #255: every catalog event read as golden-flow-events.yaml freezes it. */
class CatalogEventConsumerTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);
    private static final String HASH_C = "c".repeat(64);

    private final CatalogEventConsumer consumer = new CatalogEventConsumer(new EventEnvelopeCodec(), command -> { });

    @Test
    @SuppressWarnings("unchecked")
    void theCatalog_matchesTheFrozenSchema_requiredAndKnownKeys() throws Exception {
        Map<String, Object> root = new Yaml().load(Files.readString(
                Path.of("../../contracts/events/golden-flow-events.yaml")));
        Map<String, Map<String, Object>> defs = (Map<String, Map<String, Object>>) root.get("$defs");
        for (CatalogEvent event : CatalogEvent.ALL) {
            Map<String, Object> payload = null;
            String producer = null;
            for (Map<String, Object> def : defs.values()) {
                for (Object part : (List<Object>) def.getOrDefault("allOf", List.of())) {
                    Map<String, Object> props = (Map<String, Object>) ((Map<String, Object>) part)
                            .getOrDefault("properties", Map.of());
                    Object type = props.get("eventType");
                    if (type instanceof Map<?, ?> t && event.eventType().equals(t.get("const"))) {
                        payload = (Map<String, Object>) props.get("payload");
                        producer = (String) ((Map<String, Object>) props.get("producer")).get("const");
                    }
                }
            }
            assertThat(payload).as(event.eventType()).isNotNull();
            assertThat(event.required()).as(event.eventType())
                    .containsExactlyInAnyOrderElementsOf((List<String>) payload.get("required"));
            List<String> known = new ArrayList<>(event.required());
            known.addAll(event.optional());
            assertThat(known).as(event.eventType())
                    .containsExactlyInAnyOrderElementsOf(keysOf(payload, "properties", "x-planned-properties"));
            assertThat(event.exchange()).as(event.eventType()).isEqualTo(switch (producer) {
                case "contract-service" -> CatalogEvent.CONTRACTS;
                case "inspection-service" -> CatalogEvent.INSPECTION;
                case "bank-service" -> CatalogEvent.BANK;
                case "reputation-service" -> CatalogEvent.REPUTATION;
                case "user-service" -> CatalogEvent.USER;
                case "conversation-service" -> CatalogEvent.CONVERSATION;
                default -> throw new AssertionError(producer);
            });
        }
        assertThat(CatalogEvent.ALL).extracting(CatalogEvent::eventType).doesNotHaveDuplicates()
                .doesNotContain("contract.signed").hasSize(23);
    }

    @Test
    void everyEvent_becomesARecordOfItsSubject_andTheContentIsACanonicalTree() throws Exception {
        for (Map.Entry<String, Map<String, Object>> sample : samples().entrySet()) {
            AuditIngestCommand command = consumer.toCommand(body(sample.getKey(), sample.getValue()));
            assertThat(command.sourceEventType()).isEqualTo(sample.getKey());
            assertThat(CanonicalJson.serialize(CanonicalJson.normalizeObject(command.content()))).isNotBlank();
        }
    }

    /** #1104: without the planned keys the content, and so the record hash, is exactly the payload of today. */
    @Test
    void withoutThePlannedKeys_theContentHasOnlyTheKeysThatWereSent() throws Exception {
        for (Map.Entry<String, Map<String, Object>> sample : samples().entrySet()) {
            List<String> sent = new ArrayList<>(sample.getValue().keySet());
            sent.removeAll(CatalogEvent.of(sample.getKey()).excluded());
            assertThat(consumer.toCommand(body(sample.getKey(), sample.getValue())).content().keySet())
                    .as(sample.getKey()).containsExactlyInAnyOrderElementsOf(sent);
        }
    }

    /** #1104: planned keys are recorded as sent; the subject does not move to the organization yet. */
    @Test
    void plannedKeys_areRecordedWhenSent_andTheSubjectStays() throws Exception {
        for (Map.Entry<String, Map<String, Object>> planned : plannedSamples().entrySet()) {
            String type = planned.getKey();
            Map<String, Object> payload = samples().get(type);
            AuditIngestCommand before = consumer.toCommand(body(type, payload));
            payload.putAll(planned.getValue());
            AuditIngestCommand after = consumer.toCommand(body(type, payload));

            Map<String, Object> expected = new LinkedHashMap<>(before.content());
            planned.getValue().forEach((key, value) -> expected.put(key, String.valueOf(value)));
            assertThat(after.content()).as(type).isEqualTo(expected);
            if (before.subjectType() == SubjectType.USER_PAIR) {
                assertThat(after.subjectType()).as(type).isEqualTo(SubjectType.ORGANIZATION_PAIR);
                assertThat(after.subjectId()).as(type).isEqualTo(planned.getValue().get("buyerOrganizationId") + ":"
                        + planned.getValue().get("sellerOrganizationId"));
            } else {
                assertThat(after.subjectType()).as(type).isEqualTo(before.subjectType());
                assertThat(after.subjectId()).as(type).isEqualTo(before.subjectId());
            }
        }
    }

    @Test
    void plannedKeys_followTheFrozenSchema_onNullAndUuid() throws Exception {
        List<String> notNull = List.of("settledMilestones", "onTimeMilestones", "settledQuantityKg",
                "settledAmount", "signedAt");
        for (Map.Entry<String, Map<String, Object>> planned : plannedSamples().entrySet()) {
            String type = planned.getKey();
            for (String key : planned.getValue().keySet()) {
                if (notNull.contains(key)) {
                    assertThatThrownBy(() -> mutate(type, p -> p.put(key, null))).as(type + " " + key)
                            .isInstanceOf(InvalidEventPayloadException.class);
                } else {
                    Map<String, Object> payload = samples().get(type);
                    payload.put(key, null);
                    assertThat(consumer.toCommand(body(type, payload)).content()).as(type)
                            .containsEntry(key, null);
                }
                if (key.endsWith("OrganizationId")) {
                    assertThatThrownBy(() -> mutate(type, p -> p.put(key, "not-a-uuid"))).as(type + " " + key)
                            .isInstanceOf(InvalidEventPayloadException.class);
                }
            }
        }
    }

    /** An unknown key never costs the record: it is left out with a warning, the rest is chained. */
    @Test
    void anUnknownKey_isLeftOut_andTheRecordIsKept() throws Exception {
        Map<String, Object> payload = samples().get("contract.settled");
        payload.put("extra", "x");
        assertThat(consumer.toCommand(body("contract.settled", payload)).content())
                .containsOnlyKeys("contractId", "buyerId", "sellerId");
    }

    @Test
    void sourceTypeSubjectAndSourceHash_perEvent() throws Exception {
        Map<String, Map<String, Object>> samples = samples();
        AuditIngestCommand weighed = command("milestone.seller_weighed", samples);
        assertThat(weighed.sourceType()).isEqualTo("MILESTONE_EVENT");
        assertThat(weighed.subjectType()).isEqualTo(SubjectType.CONTRACT);
        assertThat(weighed.subjectId()).isEqualTo(samples.get("milestone.seller_weighed").get("contractId"));
        assertThat(weighed.content().get("sellerDeclaredWeight")).as("exact decimal text").isEqualTo("10000.500");
        assertThat(weighed.sourceHash()).isNull();

        AuditIngestCommand settled = command("milestone.settled", samples);
        assertThat(settled.content()).as("contact data is never chained").doesNotContainKey("recipients")
                .containsEntry("lockedAmount", "150000000.00");

        AuditIngestCommand l15 = command("inspection.report_confirmed", samples);
        assertThat(l15.sourceType()).isEqualTo("INSPECTION_REPORT");
        assertThat(l15.sourceHash()).isEqualTo(HASH_C);
        samples.get("inspection.report_confirmed").put("tier", "LEVEL_2");
        assertThat(command("inspection.report_confirmed", samples).sourceType())
                .isEqualTo("EXTERNAL_INSPECTION_REPORT");

        AuditIngestCommand remedy = command("remedy.finalized", samples);
        assertThat(remedy.sourceType()).isEqualTo("REMEDY_FINALIZED");
        assertThat(remedy.content().get("penaltyEligible")).isEqualTo("false");
        assertThat(remedy.content().get("breachCaseId")).isNull();
        assertThat(remedy.content().get("remedyLegs")).isInstanceOf(List.class);

        assertThat(command("contract.settled", samples).sourceType()).isEqualTo("CONTRACT_SETTLED");
        assertThat(command("contract.document_generated", samples).sourceHash()).isEqualTo(HASH_A);

        AuditIngestCommand lock = command("bank.security_lock_changed", samples);
        assertThat(lock.sourceType()).isEqualTo("SECURITY_LOCK_TRIGGERED");
        assertThat(lock.subjectType()).isEqualTo(SubjectType.SYSTEM);
        assertThat(lock.subjectId()).isEqualTo("SYSTEM");
        samples.get("bank.security_lock_changed").put("action", "UNLOCKED");
        assertThat(command("bank.security_lock_changed", samples).sourceType()).isEqualTo("SECURITY_UNLOCK_TRIGGERED");

        AuditIngestCommand head = command("conversation.chain_head_recorded", samples);
        assertThat(head.sourceType()).isEqualTo("CONVERSATION_CHAIN_HEAD");
        assertThat(head.subjectType()).isEqualTo(SubjectType.CONTRACT);
        assertThat(head.subjectId()).isEqualTo(samples.get("conversation.chain_head_recorded").get("contractId"));
        assertThat(head.sourceHash()).isEqualTo(HASH_B);
        assertThat(head.content()).containsEntry("lastSequence", "42");

        AuditIngestCommand large = command("bank.large_transaction_flagged", samples);
        assertThat(large.sourceType()).isEqualTo("LARGE_TRANSACTION_FLAGGED");
        assertThat(large.subjectType()).isEqualTo(SubjectType.CONTRACT);
        assertThat(large.subjectId()).isEqualTo(samples.get("bank.large_transaction_flagged").get("contractId"));
        assertThat(large.content()).containsEntry("amount", "620000000.00").containsEntry("relatedEntryId", null);

        AuditIngestCommand str = command("bank.suspicious_report_created", samples);
        Map<String, Object> strPayload = samples.get("bank.suspicious_report_created");
        assertThat(str.subjectType()).isEqualTo(SubjectType.USER_PAIR);
        assertThat(str.subjectId()).isEqualTo(strPayload.get("buyerId") + ":" + strPayload.get("sellerId"));
        assertThat(str.sourceType()).isEqualTo("STRUCTURING_REPORT");

        AuditIngestCommand cleared = command("reputation.elevated_risk_cleared", samples);
        assertThat(cleared.sourceType()).isEqualTo("AML_RISK_CLEARED");
        assertThat(cleared.content()).containsEntry("clearReason", "GOVERNANCE_APPROVED");
        assertThat(command("bank.verifier_key_registered", samples).sourceType())
                .isEqualTo("EXTERNAL_VERIFIER_KEY_REGISTERED");
        assertThat(command("inspection.level2_commissioned", samples).sourceType())
                .isEqualTo("LEVEL2_INSPECTION_COMMISSIONED");
        assertThat(command("breach.reported", samples).sourceType()).isEqualTo("BREACH_REPORTED");
        assertThat(command("contract.terminated", samples).sourceType()).isEqualTo("CONTRACT_TERMINATED");
    }

    /** #972 (D116): UNLOCK_EARLY belongs to the user, CLEAR_ELEVATED_RISK to the pair; every stage is recorded. */
    @Test
    void governanceSteps_areRecordedUnderTheUserOrThePair() throws Exception {
        String type = "reputation.governance_action_recorded";
        Map<String, Map<String, Object>> samples = samples();
        Map<String, Object> unlock = samples.get(type);
        AuditIngestCommand proposed = consumer.toCommand(body(type, unlock));
        assertThat(proposed.sourceType()).isEqualTo("REPUTATION_GOVERNANCE_ACTION");
        assertThat(proposed.subjectType()).isEqualTo(SubjectType.USER);
        assertThat(proposed.subjectId()).isEqualTo(unlock.get("targetUserId"));
        assertThat(proposed.content()).containsEntry("stage", "PROPOSED").containsEntry("arbitratorId", null);

        for (String stage : List.of("APPROVED", "REJECTED", "CANCELLED")) {
            unlock.put("stage", stage);
            assertThat(consumer.toCommand(body(type, unlock)).content()).containsEntry("stage", stage);
        }

        String buyer = id();
        String seller = id();
        Map<String, Object> clear = samples().get(type);
        clear.putAll(map("actionType", "CLEAR_ELEVATED_RISK", "lockEntryId", null, "targetUserId", null,
                "buyerId", buyer, "sellerId", seller));
        AuditIngestCommand pair = consumer.toCommand(body(type, clear));
        assertThat(pair.subjectType()).isEqualTo(SubjectType.USER_PAIR);
        assertThat(pair.subjectId()).isEqualTo(buyer + ":" + seller);
    }

    /** #847 (D132): the organization pair replaces the user pair, which may then be null. */
    @Test
    void clearingARisk_isRecordedUnderTheOrganizationPair_onceBothAreNamed() throws Exception {
        String type = "reputation.governance_action_recorded";
        String buyer = id();
        String seller = id();
        Map<String, Object> clear = samples().get(type);
        clear.putAll(map("actionType", "CLEAR_ELEVATED_RISK", "lockEntryId", null, "targetUserId", null,
                "buyerId", null, "sellerId", null, "buyerOrganizationId", buyer, "sellerOrganizationId", seller));
        AuditIngestCommand pair = consumer.toCommand(body(type, clear));
        assertThat(pair.subjectType()).isEqualTo(SubjectType.ORGANIZATION_PAIR);
        assertThat(pair.subjectId()).isEqualTo(buyer + ":" + seller);

        clear.put("sellerOrganizationId", null);
        assertThatThrownBy(() -> consumer.toCommand(body(type, clear)))
                .isInstanceOf(InvalidEventPayloadException.class);

        clear.putAll(map("buyerId", id(), "sellerId", id()));
        assertThat(consumer.toCommand(body(type, clear)).subjectType()).isEqualTo(SubjectType.USER_PAIR);
    }

    /** The codec refuses a subject type it does not know, so the envelope must read before the payload can. */
    @Test
    void anEnvelopeWithAnOrganizationPairSubject_isRead() throws Exception {
        String type = "reputation.elevated_risk_cleared";
        Map<String, Object> payload = samples().get(type);
        payload.putAll(plannedSamples().get(type));
        String pair = payload.get("buyerOrganizationId") + ":" + payload.get("sellerOrganizationId");
        Map<String, Object> event = envelope(type, payload);
        event.put("subject", Map.of("type", "ORGANIZATION_PAIR", "id", pair));
        assertThat(consumer.toCommand(JSON.writeValueAsBytes(event)).subjectId()).isEqualTo(pair);
    }

    /** #972 (D141): every create / lock / unlock / licence change of a staff account, subject the staff user. */
    @Test
    void staffAccountChanges_areRecordedUnderTheStaffUser() throws Exception {
        String type = "user.staff_account_changed";
        Map<String, Object> payload = samples().get(type);
        for (String action : List.of("CREATED", "LOCKED", "UNLOCKED", "LICENCE_SHORTENED")) {
            payload.put("action", action);
            AuditIngestCommand command = consumer.toCommand(body(type, payload));
            assertThat(command.sourceType()).isEqualTo("STAFF_ACCOUNT_CHANGED");
            assertThat(command.subjectType()).isEqualTo(SubjectType.USER);
            assertThat(command.subjectId()).isEqualTo(payload.get("userId"));
            assertThat(command.content()).containsEntry("action", action);
        }
    }

    /** D136 (#851): a consent belongs to the person who gave it, also when it is their organization's. */
    @Test
    void consentChanges_areRecordedUnderThePersonWhoGaveThem() throws Exception {
        Map<String, Object> payload = samples().get("consent.changed");
        AuditIngestCommand granted = consumer.toCommand(body("consent.changed", payload));
        assertThat(granted.sourceType()).isEqualTo("CONSENT_CHANGED");
        assertThat(granted.subjectType()).isEqualTo(SubjectType.USER);
        assertThat(granted.subjectId()).isEqualTo(payload.get("actorUserId"));
        assertThat(granted.sourceHash()).isEqualTo(HASH_A);
        assertThat(granted.content()).containsEntry("scopeType", "LISTING").containsEntry("statementVersion", "1.0");

        payload.put("action", "WITHDRAWN");
        payload.put("organizationId", null);
        assertThat(consumer.toCommand(body("consent.changed", payload)).content())
                .containsEntry("action", "WITHDRAWN").containsEntry("organizationId", null);
    }

    @Test
    void amlExpiry_keepsNullActors_andRejectsAnActorOnExpiry() throws Exception {
        String eventType = "reputation.elevated_risk_cleared";
        Map<String, Object> expiry = samples().get(eventType);
        expiry.put("clearReason", "EXPIRED_NO_RECURRENCE");
        expiry.put("clearedByArbitratorId", null);
        expiry.put("approvedByArbitratorId", null);
        expiry.put("proposedByOperatorId", null);

        AuditIngestCommand command = consumer.toCommand(body(eventType, expiry));
        assertThat(command.sourceType()).isEqualTo("AML_RISK_CLEARED");
        assertThat(command.content()).containsEntry("clearReason", "EXPIRED_NO_RECURRENCE")
                .containsEntry("clearedByArbitratorId", null)
                .containsEntry("approvedByArbitratorId", null)
                .containsEntry("proposedByOperatorId", null);

        expiry.put("proposedByOperatorId", id());
        assertThatThrownBy(() -> consumer.toCommand(body(eventType, expiry)))
                .isInstanceOf(InvalidEventPayloadException.class);
    }

    @Test
    void aPayloadOutsideTheFrozenShape_isRefused() throws Exception {
        List<Runnable> bad = new ArrayList<>();
        bad.add(() -> mutate("milestone.seller_weighed", p -> p.remove("declarationNumber")));
        bad.add(() -> mutate("milestone.seller_weighed", p -> p.put("milestoneId", "not-a-uuid")));
        bad.add(() -> mutate("milestone.buyer_confirmed", p -> p.put("confirmedBy", null)));
        bad.add(() -> mutate("inspection.report_confirmed", p -> p.put("reportHash", "ABC")));
        bad.add(() -> mutate("inspection.report_confirmed", p -> p.put("tier", "LEVEL_3")));
        bad.add(() -> mutate("bank.security_lock_changed", p -> p.put("action", "PAUSED")));
        bad.add(() -> mutate("reputation.elevated_risk_cleared", p -> p.put("clearReason", "OTHER")));
        bad.add(() -> mutate("reputation.elevated_risk_cleared", p -> p.put("approvedByArbitratorId", null)));
        bad.add(() -> mutate("milestone.seller_weighed", p -> p.put("deliveryCertificateFileId", null)));
        bad.add(() -> mutate("reputation.governance_action_recorded", p -> p.put("actionType", "OTHER")));
        bad.add(() -> mutate("reputation.governance_action_recorded", p -> p.put("stage", "DONE")));
        bad.add(() -> mutate("reputation.governance_action_recorded", p -> p.put("targetUserId", null)));
        bad.add(() -> mutate("reputation.governance_action_recorded", p -> p.put("buyerId", id())));
        bad.add(() -> mutate("reputation.governance_action_recorded", p -> p.put("operatorId", null)));
        bad.add(() -> mutate("user.staff_account_changed", p -> p.put("action", "DELETED")));
        bad.add(() -> mutate("consent.changed", p -> p.put("action", "EXPIRED")));
        bad.add(() -> mutate("consent.changed", p -> p.put("statementHash", "abc")));
        bad.add(() -> mutate("consent.changed", p -> p.remove("actorUserId")));
        bad.add(() -> mutate("bank.large_transaction_flagged", p -> p.put("transferId", "not-a-uuid")));
        bad.add(() -> mutate("conversation.chain_head_recorded", p -> p.put("headHash", "not-a-hash")));
        bad.add(() -> mutate("conversation.chain_head_recorded", p -> p.put("conversationId", "not-a-uuid")));
        bad.add(() -> mutate("conversation.chain_head_recorded", p -> p.remove("lastSequence")));
        bad.add(() -> mutate("user.staff_account_changed", p -> p.put("userId", "not-a-uuid")));
        bad.add(() -> mutate("user.staff_account_changed", p -> p.remove("actorUserId")));
        for (Runnable r : bad) {
            assertThatThrownBy(r::run).isInstanceOf(InvalidEventPayloadException.class);
        }
        assertThatThrownBy(() -> consumer.toCommand(body("contract.withdrawn", Map.of("contractId", id()))))
                .isInstanceOf(InvalidEventPayloadException.class);
        assertThatThrownBy(() -> consumer.toCommand("{not json".getBytes()))
                .isInstanceOf(InvalidEventPayloadException.class);
    }

    @Test
    void nullableKeys_mayBeNull_andTheEnvelopeSubjectMustBeTheContract() throws Exception {
        Map<String, Map<String, Object>> samples = samples();
        samples.get("breach.reported").put("milestoneId", null);
        assertThat(command("breach.reported", samples).content().get("milestoneId")).isNull();

        Map<String, Object> event = envelope("milestone.settled", samples.get("milestone.settled"));
        event.put("subject", Map.of("type", "CONTRACT", "id", id()));
        assertThatThrownBy(() -> consumer.toCommand(JSON.writeValueAsBytes(event)))
                .isInstanceOf(InvalidEventPayloadException.class);
    }

    private void mutate(String type, java.util.function.Consumer<Map<String, Object>> change) {
        try {
            Map<String, Object> payload = samples().get(type);
            change.accept(payload);
            consumer.toCommand(body(type, payload));
        } catch (InvalidEventPayloadException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private AuditIngestCommand command(String type, Map<String, Map<String, Object>> samples) throws Exception {
        return consumer.toCommand(body(type, samples.get(type)));
    }

    @SuppressWarnings("unchecked")
    private static List<String> keysOf(Map<String, Object> payload, String... groups) {
        List<String> keys = new ArrayList<>();
        for (String group : groups) {
            keys.addAll(((Map<String, Object>) payload.getOrDefault(group, Map.of())).keySet());
        }
        return keys;
    }

    /** The x-planned-properties of the catalog events, with a value each. */
    private static Map<String, Map<String, Object>> plannedSamples() {
        Map<String, Map<String, Object>> s = new LinkedHashMap<>();
        s.put("remedy.finalized", map("buyerOrganizationId", id(), "sellerOrganizationId", id()));
        s.put("contract.terminated", map("undeliveredQuantity", new BigDecimal("1250.500")));
        s.put("contract.settled", map("buyerOrganizationId", id(), "sellerOrganizationId", id(),
                "settledMilestones", 3, "onTimeMilestones", 2, "settledQuantityKg", new BigDecimal("29400.500"),
                "settledAmount", "441000000.00", "signedAt", "2026-11-01T03:00:00Z"));
        s.put("contract.document_generated", map("signingCertificateFingerprint", "AB:".repeat(31) + "CD"));
        s.put("bank.suspicious_report_created", map("buyerOrganizationId", id(), "sellerOrganizationId", id()));
        s.put("reputation.elevated_risk_cleared", map("buyerOrganizationId", id(), "sellerOrganizationId", id()));
        s.put("reputation.governance_action_recorded", map("targetOrganizationId", id(), "buyerOrganizationId", id(),
                "sellerOrganizationId", id()));
        return s;
    }

    /** One valid payload per catalog event, in the shapes golden-flow-events.yaml freezes. */
    static Map<String, Map<String, Object>> samples() {
        String contract = id();
        String milestone = id();
        Map<String, Map<String, Object>> s = new LinkedHashMap<>();
        s.put("milestone.seller_weighed", map("contractId", contract, "milestoneId", milestone, "declarationNumber", 1,
                "sellerDeclaredWeight", new BigDecimal("10000.500"), "sellerEvidenceFileId", id()));
        s.put("milestone.buyer_received", map("contractId", contract, "milestoneId", milestone,
                "buyerReceivedWeight", new BigDecimal("9800"), "buyerEvidenceFileId", id(),
                "deliveryCertificateFileId", id(), "receivedAt", "2026-11-24T03:00:00Z"));
        s.put("milestone.buyer_confirmed", map("contractId", contract, "milestoneId", milestone, "confirmedBy", "BUYER"));
        s.put("milestone.settled", map("contractId", contract, "milestoneId", milestone, "lockedAmount",
                "150000000.00", "actualAmount", "147000000.00", "recipients",
                List.of(map("role", "BUYER", "userId", id(), "email", "buyer@example.com"))));
        s.put("milestone.force_majeure_claimed", map("contractId", contract, "milestoneId", milestone,
                "forceMajeureClaimId", id()));
        s.put("milestone.force_majeure_resolved", map("contractId", contract, "milestoneId", milestone,
                "forceMajeureClaimId", id(), "decision", "APPROVE"));
        s.put("milestone.cancelled_with_penalty", map("contractId", contract, "milestoneId", milestone,
                "remedyDecisionId", id(), "finalBreachingRole", "SELLER", "breachReasonCode", "SHORTFALL",
                "penaltyAmount", "12000000.00"));
        s.put("breach.reported", map("breachCaseId", id(), "contractId", contract, "milestoneId", milestone,
                "requestedBy", "BUYER", "allegedBreachingRole", "SELLER", "breachReasonCode",
                "QUALITY_BELOW_COMMITTED", "severity", "MATERIAL"));
        s.put("remedy.finalized", map("remedyDecisionId", id(), "attributionDecisionId", id(), "breachCaseId", null,
                "contractId", contract, "buyerId", id(), "sellerId", id(), "affectedMilestoneIds", List.of(),
                "settledMilestoneCount", 2, "finalBreachingRole", null, "breachReasonCode", null,
                "qualityDisposition", null, "decisionSource", "SYSTEM", "penaltyEligible", false,
                "reputationEligible", false, "remedyLegs", List.of(map("remedyLegId", id(), "remedyType",
                        "PAYMENT_REFUND", "fundType", "BUYER_DEPOSIT", "role", "BUYER", "amount", "15000000.00"))));
        s.put("contract.terminated", map("contractId", contract, "terminationType", "WITHDRAW_OFFER", "requestedBy",
                "BUYER", "finalBreachingRole", null, "breachReasonCode", null, "remedyDecisionId", null,
                "breachCaseId", null, "affectedMilestoneIds", List.of(), "supersededByContractId", null,
                "replacesContractId", null));
        s.put("contract.settled", map("contractId", contract, "buyerId", id(), "sellerId", id()));
        s.put("contract.document_generated", map("documentId", id(), "contractId", contract, "documentType",
                "FINAL_SIGNED_CONTRACT", "fileId", id(), "sourceContentHash", HASH_A, "documentFileHash", HASH_B,
                "templateCode", "COFFEE_SALE", "templateVersion", "1.0", "generatedAt", "2026-11-24T03:00:00Z"));
        s.put("inspection.report_confirmed", map("reportId", id(), "contractId", contract, "milestoneId", milestone,
                "tier", "LEVEL_1_5", "normalizedResult", map("status", "COMPLETE", "acceptedQuantityKg", "9800.000"),
                "resultHash", HASH_A, "reportFileHash", HASH_B, "reportHash", HASH_C,
                "confirmedAt", "2026-11-24T03:00:00Z", "inspectorId", id()));
        s.put("inspection.level2_commissioned", map("contractId", contract, "commissionId", id(), "org", "SGS",
                "requestedAt", "2026-11-24T03:00:00Z"));
        s.put("bank.verifier_key_registered", map("publicKeyFingerprint", "SHA256:abc", "rotationSignedByOldKey", null));
        s.put("bank.security_lock_changed", map("action", "LOCKED", "verifierOrgId", "VICOFA", "reason", "hash mismatch",
                "signedPayload", map("nonce", "n-1", "signature", "sig")));
        s.put("conversation.chain_head_recorded", map("conversationId", id(), "contractId", contract,
                "lastSequence", 42, "headHash", HASH_B, "recordedAt", "2026-11-24T03:00:00Z"));
        s.put("bank.large_transaction_flagged", map("transferId", id(), "relatedEntryId", null, "contractId", contract,
                "userId", id(), "amount", "620000000.00", "transferType", "LOCK_MILESTONE",
                "occurredAt", "2026-11-24T03:00:00Z"));
        s.put("bank.suspicious_report_created", map("buyerId", id(), "sellerId", id(),
                "windowEnd", "2026-11-24T00:00:00Z", "reportHash", HASH_A));
        s.put("reputation.elevated_risk_cleared", map("buyerId", id(), "sellerId", id(),
                "clearReason", "GOVERNANCE_APPROVED", "clearedByArbitratorId", id(),
                "reason", "verified trade pattern", "proposedByOperatorId", id(), "approvedByArbitratorId", id()));
        s.put("reputation.governance_action_recorded", map("actionId", id(), "actionType", "UNLOCK_EARLY",
                "stage", "PROPOSED", "lockEntryId", id(), "targetUserId", id(), "buyerId", null, "sellerId", null,
                "operatorId", id(), "arbitratorId", null, "reason", "paid in full", "note", null,
                "occurredAt", "2026-11-24T03:00:00Z"));
        s.put("user.staff_account_changed", map("userId", id(), "role", "OPERATOR", "action", "CREATED",
                "actorUserId", id(), "reason", null, "authorizationExpiresAt", null,
                "occurredAt", "2026-11-24T03:00:00Z"));
        s.put("consent.changed", map("consentRecordId", id(), "code", "LISTING_AUTO_INTRODUCTION", "scopeType",
                "LISTING", "scopeId", id(), "action", "GRANTED", "statementVersion", "1.0", "statementHash", HASH_A,
                "actorUserId", id(), "organizationId", id(), "recordedAt", "2026-12-30T03:00:00.123456Z"));
        return s;
    }

    static byte[] body(String type, Map<String, Object> payload) throws Exception {
        return JSON.writeValueAsBytes(envelope(type, payload));
    }

    static Map<String, Object> envelope(String type, Map<String, Object> payload) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", id());
        event.put("eventType", type);
        event.put("eventVersion", 1);
        event.put("occurredAt", "2026-11-24T03:00:00Z");
        event.put("producer", "contract-service");
        event.put("aggregateId", payload.getOrDefault("contractId", "SYSTEM"));
        event.put("correlationId", id());
        event.put("payload", payload);
        return event;
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }
}
