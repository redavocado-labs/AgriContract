package com.agricontract.audit.infrastructure.messaging;

import com.agricontract.audit.domain.model.SubjectType;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * One event of the audit ingestion catalog (hash-chain §2.4, #255, D98), read from golden-flow-events.yaml as frozen.
 * contract.signed keeps its own consumer (ContractSignedConsumer); everything else is described here and read by
 * {@link CatalogEventConsumer}.
 *
 * @param exchange      the producer's topic exchange; the routing key is the event type
 * @param required      payload keys that must be present (null allowed only when also in {@code nullable})
 * @param optional      payload keys kept when present, x-planned-properties included: a record cannot be completed
 *                      later, so audit-service knows a planned key before its producer sends it (#1104)
 * @param excluded      payload keys never written to the chain (contact data: governance §6 minimisation)
 * @param uuidKeys      keys whose non-null value must be a UUID
 * @param hashKeys      keys whose value must be 64 lowercase hex characters
 * @param sourceHashKey the key copied to source_hash (hash of the source object), or null
 * @param sourceType    the source_type, from the payload when it depends on it (tier, action)
 * @param subjectType   who the record belongs to, from the payload when it depends on it (governance action type)
 */
public record CatalogEvent(String eventType, String exchange, List<String> required, List<String> optional,
                    Set<String> nullable, Set<String> excluded, Set<String> uuidKeys, Set<String> hashKeys,
                    String sourceHashKey, Function<JsonNode, String> sourceType,
                    Function<JsonNode, SubjectType> subjectType) {

    CatalogEvent(String eventType, String exchange, List<String> required, List<String> optional,
                 Set<String> nullable, Set<String> excluded, Set<String> uuidKeys, Set<String> hashKeys,
                 String sourceHashKey, Function<JsonNode, String> sourceType, SubjectType subjectType) {
        this(eventType, exchange, required, optional, nullable, excluded, uuidKeys, hashKeys, sourceHashKey,
                sourceType, p -> subjectType);
    }

    static final String CONTRACTS = "agricontract.contracts";
    static final String INSPECTION = "agricontract.inspection";
    static final String BANK = "agricontract.bank";
    static final String REPUTATION = "agricontract.reputation";
    static final String USER = "agricontract.user";
    static final String CONVERSATION = "agricontract.conversation";
    /** Planned (D132). A risk event that names both organizations belongs to that pair, not to the user pair (#847). */
    private static final List<String> ORGANIZATION_PAIR_KEYS = List.of("buyerOrganizationId", "sellerOrganizationId");
    private static final Set<String> RISK_CLEAR_ACTOR_KEYS = Set.of(
            "clearedByArbitratorId", "proposedByOperatorId", "approvedByArbitratorId");

    /**
     * The subject id: the contract, "buyer:seller" for a user or an organization pair, "SYSTEM" for the system, the
     * user for a user (userId of a staff account change, targetUserId of an UNLOCK_EARLY governance step, actorUserId
     * of a consent).
     */
    static String subjectId(SubjectType type, Map<String, Object> content) {
        return switch (type) {
            case CONTRACT -> (String) content.get("contractId");
            case USER_PAIR -> content.get("buyerId") + ":" + content.get("sellerId");
            case ORGANIZATION_PAIR -> content.get("buyerOrganizationId") + ":" + content.get("sellerOrganizationId");
            case SYSTEM -> "SYSTEM";
            case USER -> (String) Stream.of("userId", "targetUserId", "actorUserId").filter(content::containsKey)
                    .findFirst().map(content::get).orElseThrow();
        };
    }

    public static final List<CatalogEvent> ALL = List.of(
            contract("milestone.seller_weighed", "MILESTONE_EVENT",
                    List.of("contractId", "milestoneId", "declarationNumber", "sellerDeclaredWeight",
                            "sellerEvidenceFileId"),
                    List.of("deliveryCertificateFileId"), Set.of(),
                    Set.of("contractId", "milestoneId", "sellerEvidenceFileId", "deliveryCertificateFileId"),
                    Set.of(), null),
            contract("milestone.buyer_received", "MILESTONE_EVENT",
                    List.of("contractId", "milestoneId", "buyerReceivedWeight", "buyerEvidenceFileId", "receivedAt"),
                    List.of("deliveryCertificateFileId"), Set.of(),
                    Set.of("contractId", "milestoneId", "buyerEvidenceFileId", "deliveryCertificateFileId"),
                    Set.of(), null),
            contract("milestone.buyer_confirmed", "MILESTONE_EVENT",
                    List.of("contractId", "milestoneId", "confirmedBy"), List.of(), Set.of(),
                    Set.of("contractId", "milestoneId"), Set.of(), null),
            new CatalogEvent("milestone.settled", CONTRACTS,
                    List.of("contractId", "milestoneId", "lockedAmount", "actualAmount", "recipients"), List.of(),
                    Set.of(), Set.of("recipients"), Set.of("contractId", "milestoneId"), Set.of(), null,
                    p -> "MILESTONE_EVENT", SubjectType.CONTRACT),
            contract("milestone.force_majeure_claimed", "MILESTONE_EVENT",
                    List.of("contractId", "milestoneId", "forceMajeureClaimId"), List.of(), Set.of(),
                    Set.of("contractId", "milestoneId", "forceMajeureClaimId"), Set.of(), null),
            contract("milestone.force_majeure_resolved", "MILESTONE_EVENT",
                    List.of("contractId", "milestoneId", "forceMajeureClaimId", "decision"), List.of(), Set.of(),
                    Set.of("contractId", "milestoneId", "forceMajeureClaimId"), Set.of(), null),
            contract("milestone.cancelled_with_penalty", "MILESTONE_EVENT",
                    List.of("contractId", "milestoneId", "remedyDecisionId", "finalBreachingRole",
                            "breachReasonCode", "penaltyAmount"), List.of(), Set.of(),
                    Set.of("contractId", "milestoneId", "remedyDecisionId"), Set.of(), null),
            contract("breach.reported", "BREACH_REPORTED",
                    List.of("breachCaseId", "contractId", "milestoneId", "requestedBy", "allegedBreachingRole",
                            "breachReasonCode", "severity"), List.of(),
                    Set.of("milestoneId", "allegedBreachingRole"),
                    Set.of("breachCaseId", "contractId", "milestoneId"), Set.of(), null),
            contract("remedy.finalized", "REMEDY_FINALIZED",
                    List.of("remedyDecisionId", "attributionDecisionId", "breachCaseId", "contractId", "buyerId",
                            "sellerId", "affectedMilestoneIds", "settledMilestoneCount", "finalBreachingRole",
                            "breachReasonCode", "qualityDisposition", "decisionSource", "penaltyEligible",
                            "reputationEligible", "remedyLegs"), ORGANIZATION_PAIR_KEYS,
                    Set.of("breachCaseId", "finalBreachingRole", "breachReasonCode", "qualityDisposition",
                            "buyerOrganizationId", "sellerOrganizationId"),
                    Set.of("remedyDecisionId", "attributionDecisionId", "breachCaseId", "contractId", "buyerId",
                            "sellerId", "buyerOrganizationId", "sellerOrganizationId"), Set.of(), null),
            contract("contract.terminated", "CONTRACT_TERMINATED",
                    List.of("contractId", "terminationType", "requestedBy", "finalBreachingRole", "breachReasonCode",
                            "remedyDecisionId", "breachCaseId", "affectedMilestoneIds", "supersededByContractId",
                            "replacesContractId"), List.of("undeliveredQuantity"),
                    Set.of("requestedBy", "finalBreachingRole", "breachReasonCode", "remedyDecisionId",
                            "breachCaseId", "supersededByContractId", "replacesContractId", "undeliveredQuantity"),
                    Set.of("contractId", "remedyDecisionId", "breachCaseId", "supersededByContractId",
                            "replacesContractId"), Set.of(), null),
            contract("contract.settled", "CONTRACT_SETTLED",
                    List.of("contractId", "buyerId", "sellerId"),
                    List.of("buyerOrganizationId", "sellerOrganizationId", "settledMilestones", "onTimeMilestones",
                            "settledQuantityKg", "settledAmount", "signedAt"),
                    Set.of("buyerOrganizationId", "sellerOrganizationId"),
                    Set.of("contractId", "buyerId", "sellerId", "buyerOrganizationId", "sellerOrganizationId"),
                    Set.of(), null),
            contract("contract.document_generated", "CONTRACT_DOCUMENT_GENERATED",
                    List.of("documentId", "contractId", "documentType", "fileId", "sourceContentHash",
                            "documentFileHash", "templateCode", "templateVersion", "generatedAt"),
                    List.of("signingCertificateFingerprint"), Set.of("signingCertificateFingerprint"),
                    Set.of("documentId", "contractId", "fileId"), Set.of("sourceContentHash", "documentFileHash"),
                    "sourceContentHash"),
            new CatalogEvent("inspection.report_confirmed", INSPECTION,
                    List.of("reportId", "contractId", "milestoneId", "tier", "normalizedResult", "resultHash",
                            "reportFileHash", "reportHash", "confirmedAt"),
                    List.of("inspectorId", "confirmedByOperatorId"), Set.of(), Set.of(),
                    Set.of("reportId", "contractId", "milestoneId", "inspectorId", "confirmedByOperatorId"),
                    Set.of("resultHash", "reportFileHash", "reportHash"), "reportHash",
                    p -> switch (p.path("tier").asText()) {
                        case "LEVEL_1_5" -> "INSPECTION_REPORT";
                        case "LEVEL_2" -> "EXTERNAL_INSPECTION_REPORT";
                        default -> throw new InvalidEventPayloadException("tier is not LEVEL_1_5 or LEVEL_2");
                    }, SubjectType.CONTRACT),
            new CatalogEvent("inspection.level2_commissioned", INSPECTION,
                    List.of("contractId", "commissionId", "org", "requestedAt"), List.of(), Set.of(), Set.of(),
                    Set.of("contractId", "commissionId"), Set.of(), null, p -> "LEVEL2_INSPECTION_COMMISSIONED",
                    SubjectType.CONTRACT),
            new CatalogEvent("bank.verifier_key_registered", BANK, List.of("publicKeyFingerprint"),
                    List.of("rotationSignedByOldKey"), Set.of("rotationSignedByOldKey"), Set.of(), Set.of(),
                    // The fingerprint is not a hex digest (the schema only asks for text): content, not source_hash.
                    Set.of(), null, p -> "EXTERNAL_VERIFIER_KEY_REGISTERED", SubjectType.SYSTEM),
            new CatalogEvent("bank.security_lock_changed", BANK,
                    List.of("action", "verifierOrgId", "reason", "signedPayload"), List.of(), Set.of(), Set.of(),
                    Set.of(), Set.of(), null,
                    p -> switch (p.path("action").asText()) {
                        case "LOCKED" -> "SECURITY_LOCK_TRIGGERED";
                        case "UNLOCKED" -> "SECURITY_UNLOCK_TRIGGERED";
                        default -> throw new InvalidEventPayloadException("action is not LOCKED or UNLOCKED");
                    }, SubjectType.SYSTEM),
            // D151: the hourly head of a contract chat's hash chain; a rewritten chain no longer matches it.
            new CatalogEvent("conversation.chain_head_recorded", CONVERSATION,
                    List.of("conversationId", "contractId", "lastSequence", "headHash", "recordedAt"), List.of(),
                    Set.of(), Set.of(), Set.of("conversationId", "contractId"), Set.of("headHash"), "headHash",
                    p -> "CONVERSATION_CHAIN_HEAD", SubjectType.CONTRACT),
            // D163: a transfer of at least 500M VND, evidence for the reporting duty (bank §3.4).
            new CatalogEvent("bank.large_transaction_flagged", BANK,
                    List.of("transferId", "contractId", "userId", "amount", "transferType", "occurredAt"),
                    List.of("relatedEntryId"), Set.of("relatedEntryId"), Set.of(),
                    Set.of("transferId", "relatedEntryId", "contractId", "userId"), Set.of(), null,
                    p -> "LARGE_TRANSACTION_FLAGGED", SubjectType.CONTRACT),
            new CatalogEvent("bank.suspicious_report_created", BANK,
                    List.of("buyerId", "sellerId", "windowEnd", "reportHash"), ORGANIZATION_PAIR_KEYS,
                    Set.copyOf(ORGANIZATION_PAIR_KEYS), Set.of(),
                    Set.of("buyerId", "sellerId", "buyerOrganizationId", "sellerOrganizationId"), Set.of("reportHash"),
                    "reportHash", p -> "STRUCTURING_REPORT", CatalogEvent::pairSubject),
            new CatalogEvent("reputation.elevated_risk_cleared", REPUTATION,
                    List.of("buyerId", "sellerId", "clearReason", "clearedByArbitratorId", "reason",
                            "proposedByOperatorId", "approvedByArbitratorId"), ORGANIZATION_PAIR_KEYS,
                    Set.of("clearedByArbitratorId", "proposedByOperatorId", "approvedByArbitratorId",
                            "buyerOrganizationId", "sellerOrganizationId"), Set.of(),
                    Set.of("buyerId", "sellerId", "clearedByArbitratorId", "proposedByOperatorId",
                            "approvedByArbitratorId", "buyerOrganizationId", "sellerOrganizationId"), Set.of(), null,
                    CatalogEvent::riskClearedSourceType, CatalogEvent::pairSubject),
            // D116: one record per maker-checker step. CANCELLED (D141) is written by the system, no arbitrator.
            new CatalogEvent("reputation.governance_action_recorded", REPUTATION,
                    List.of("actionId", "actionType", "stage", "lockEntryId", "targetUserId", "buyerId", "sellerId",
                            "operatorId", "arbitratorId", "reason", "note", "occurredAt"),
                    List.of("targetOrganizationId", "buyerOrganizationId", "sellerOrganizationId"),
                    Set.of("lockEntryId", "targetUserId", "buyerId", "sellerId", "arbitratorId", "note",
                            "targetOrganizationId", "buyerOrganizationId", "sellerOrganizationId"), Set.of(),
                    Set.of("actionId", "lockEntryId", "targetUserId", "buyerId", "sellerId", "operatorId",
                            "arbitratorId", "targetOrganizationId", "buyerOrganizationId", "sellerOrganizationId"),
                    Set.of(), null, CatalogEvent::governanceSourceType, CatalogEvent::governanceSubject),
            // D141: ADMIN creates and locks staff alone, so every change leaves a record that cannot be removed.
            new CatalogEvent("user.staff_account_changed", USER,
                    List.of("userId", "role", "action", "actorUserId", "reason", "occurredAt"),
                    List.of("authorizationExpiresAt"), Set.of("reason", "authorizationExpiresAt"), Set.of(),
                    Set.of("userId", "actorUserId"), Set.of(), null, p -> switch (p.path("action").asText()) {
                        case "CREATED", "LOCKED", "UNLOCKED", "LICENCE_SHORTENED" -> "STAFF_ACCOUNT_CHANGED";
                        default -> throw new InvalidEventPayloadException("Unknown staff account action");
                    }, SubjectType.USER),
            // D136 (#851): which wording a person agreed to or withdrew, and when. Evidence only: "is it granted" is
            // answered by user-service.
            new CatalogEvent("consent.changed", USER,
                    List.of("consentRecordId", "code", "scopeType", "scopeId", "action", "statementVersion",
                            "statementHash", "actorUserId", "recordedAt"), List.of("organizationId"),
                    Set.of("organizationId"), Set.of(), Set.of("consentRecordId", "actorUserId", "organizationId"),
                    Set.of("statementHash"), "statementHash", p -> switch (p.path("action").asText()) {
                        case "GRANTED", "WITHDRAWN" -> "CONSENT_CHANGED";
                        default -> throw new InvalidEventPayloadException("Unknown consent action");
                    }, SubjectType.USER));

    private static final Set<String> GOVERNANCE_STAGES = Set.of("PROPOSED", "APPROVED", "REJECTED", "CANCELLED");

    private static String governanceSourceType(JsonNode payload) {
        if (!GOVERNANCE_STAGES.contains(payload.path("stage").asText())) {
            throw new InvalidEventPayloadException("Unknown governance stage");
        }
        return "REPUTATION_GOVERNANCE_ACTION";
    }

    /**
     * golden-flow-events contract note: UNLOCK_EARLY names the user, CLEAR_ELEVATED_RISK the pair; never both.
     * The organization pair replaces the user pair (D132, reputation design §8), so buyerId and sellerId may then be
     * null.
     */
    private static SubjectType governanceSubject(JsonNode payload) {
        boolean user = switch (payload.path("actionType").asText()) {
            case "UNLOCK_EARLY" -> true;
            case "CLEAR_ELEVATED_RISK" -> false;
            default -> throw new InvalidEventPayloadException("Unknown governance actionType");
        };
        for (String key : List.of("lockEntryId", "targetUserId")) {
            if (payload.path(key).isNull() == user) {
                throw new InvalidEventPayloadException(key + (user ? " is required" : " must be null")
                        + " for " + payload.path("actionType").asText());
            }
        }
        if (!user && namesOrganizationPair(payload)) {
            return SubjectType.ORGANIZATION_PAIR;
        }
        for (String key : List.of("buyerId", "sellerId")) {
            if (payload.path(key).isNull() != user) {
                throw new InvalidEventPayloadException(key + (user ? " must be null" : " is required")
                        + " for " + payload.path("actionType").asText());
            }
        }
        return user ? SubjectType.USER : SubjectType.USER_PAIR;
    }

    private static SubjectType pairSubject(JsonNode payload) {
        return namesOrganizationPair(payload) ? SubjectType.ORGANIZATION_PAIR : SubjectType.USER_PAIR;
    }

    /** One organization alone names no pair: the record then stays with the user pair instead of being lost. */
    private static boolean namesOrganizationPair(JsonNode payload) {
        return ORGANIZATION_PAIR_KEYS.stream().allMatch(payload::hasNonNull);
    }

    private static String riskClearedSourceType(JsonNode payload) {
        boolean expired = switch (payload.path("clearReason").asText()) {
            case "GOVERNANCE_APPROVED" -> false;
            case "EXPIRED_NO_RECURRENCE" -> true;
            default -> throw new InvalidEventPayloadException("Unknown clearReason");
        };
        for (String key : RISK_CLEAR_ACTOR_KEYS) {
            if (payload.path(key).isNull() != expired) {
                throw new InvalidEventPayloadException(key + (expired ? " must be null for expiry"
                        : " is required for governance approval"));
            }
        }
        return "AML_RISK_CLEARED";
    }

    private static CatalogEvent contract(String eventType, String sourceType, List<String> required,
                                         List<String> optional, Set<String> nullable, Set<String> uuidKeys,
                                         Set<String> hashKeys, String sourceHashKey) {
        return new CatalogEvent(eventType, CONTRACTS, required, optional, nullable, Set.of(), uuidKeys, hashKeys,
                sourceHashKey, p -> sourceType, SubjectType.CONTRACT);
    }

    public static String queue(String eventType) {
        return "audit-svc." + eventType;
    }

    static CatalogEvent of(String eventType) {
        return ALL.stream().filter(e -> e.eventType().equals(eventType)).findFirst().orElse(null);
    }
}
