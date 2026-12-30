package com.agricontract.product.testsupport;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** contract-service events as RabbitMQ delivers them; the consumer tests check the same shapes against contracts/. */
public final class ContractEvents {

    private ContractEvents() {
    }

    public static Message created(UUID eventId, String contractId, String listingId, String quantity) {
        return event(eventId, "contract.created", contractId, listingId, quantity,
                "\"createdAt\":\"2026-11-10T03:00:00Z\"");
    }

    public static Message signed(UUID eventId, String contractId, String listingId, String quantity) {
        return event(eventId, "contract.signed", contractId, listingId, quantity, """
                "commodity":"COFFEE","buyerId":"a87ff679-a2f3-471d-8181-a67b7542122c",
                "sellerId":"e4da3b7f-bbce-4345-9777-2b0674a318d5","totalAmount":"225000000.00",
                "buyerDepositAmount":"22500000.00","sellerDepositAmount":"22500000.00",
                "signedContentHash":"%s","signedAt":"2026-11-10T03:00:00Z"
                """.formatted("a".repeat(64)));
    }

    /** contract.activated, contract.activation_failed or contract.withdrawn */
    public static Message inventory(UUID eventId, String eventType, String timestampField, String contractId,
                                    String listingId, String quantity) {
        return event(eventId, eventType, contractId, listingId, quantity,
                "\"%s\":\"2026-11-10T03:00:00Z\"".formatted(timestampField));
    }

    /** @param undeliveredQuantity a JSON number or "null"; null leaves the field out, as before #1154 */
    public static Message terminated(UUID eventId, String contractId, String terminationType,
                                     String undeliveredQuantity) {
        return new Message(terminatedBody(eventId, contractId, terminationType, undeliveredQuantity)
                .getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }

    public static String terminatedBody(UUID eventId, String contractId, String terminationType,
                                        String undeliveredQuantity) {
        return """
                {"eventId":"%s","eventType":"contract.terminated","eventVersion":1,
                 "occurredAt":"2026-11-10T03:00:00Z","producer":"contract-service","aggregateId":"%s",
                 "payload":{"contractId":"%s","terminationType":"%s","requestedBy":"BUYER",
                            "finalBreachingRole":null,"breachReasonCode":null,
                            "remedyDecisionId":"3c59dc04-8e88-4024-bbe8-079a5c74d079","breachCaseId":null,
                            "affectedMilestoneIds":["b6d767d2-f8ed-4d21-a44b-0e5886680cb9"],
                            "supersededByContractId":null,"replacesContractId":null%s}}
                """.formatted(eventId, contractId, contractId, terminationType,
                undeliveredQuantity == null ? "" : ",\"undeliveredQuantity\":" + undeliveredQuantity);
    }

    private static Message event(UUID eventId, String eventType, String contractId, String listingId, String quantity,
                                 String otherFields) {
        String body = """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"occurredAt":"2026-11-10T03:00:00Z",
                 "producer":"contract-service","aggregateId":"%s",
                 "payload":{"contractId":"%s","listingId":"%s","reservedQuantity":%s,%s}}
                """.formatted(eventId, eventType, contractId, contractId, listingId, quantity, otherFields);
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
