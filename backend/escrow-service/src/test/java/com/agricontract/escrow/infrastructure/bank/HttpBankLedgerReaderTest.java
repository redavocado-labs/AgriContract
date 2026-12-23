package com.agricontract.escrow.infrastructure.bank;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HttpBankLedgerReaderTest {

    @Test
    void readsOnlyParticipantEntriesUsingTheInternalLedgerContract() throws Exception {
        UUID participant = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID contract = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID milestone = UUID.fromString("00000000-0000-0000-0000-000000000003");
        UUID remedyDecision = UUID.fromString("00000000-0000-0000-0000-000000000004");
        Instant from = Instant.parse("2026-10-01T00:00:00Z");
        Instant to = Instant.parse("2026-11-01T00:00:00Z");
        Instant createdAt = Instant.parse("2026-10-08T18:30:00Z");

        ObjectMapper mapper = new ObjectMapper();
        ArrayNode payload = mapper.createArrayNode();
        ObjectNode ownEntry = payload.addObject()
                .put("entryId", "00000000-0000-0000-0000-000000000005")
                .put("sourceEventId", "00000000-0000-0000-0000-000000000006")
                .put("contractId", contract.toString())
                .put("milestoneId", milestone.toString())
                .put("userId", participant.toString())
                .put("entryType", "RELEASE_TO_SELLER")
                .put("fundType", "MILESTONE_PAYMENT")
                .put("remedyDecisionId", remedyDecision.toString())
                .put("remedyLegId", "00000000-0000-0000-0000-000000000007")
                .put("amount", "123456.70")
                .put("createdAt", createdAt.toString());
        payload.add(ownEntry.deepCopy()
                .put("entryId", "00000000-0000-0000-0000-000000000008")
                .put("sourceEventId", "00000000-0000-0000-0000-000000000009")
                .put("userId", "00000000-0000-0000-0000-000000000010"));
        FrozenSchemas.assertApiSchema("LedgerEntryList", payload);
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);

        AtomicReference<String> secret = new AtomicReference<>();
        AtomicReference<String> query = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/bank/ledger", exchange -> {
            try (exchange) {
                secret.set(exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
                query.set(exchange.getRequestURI().getQuery());
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var client = new HttpBankLedgerReader("http://127.0.0.1:" + server.getAddress().getPort(),
                    "bank-test-secret", Duration.ofSeconds(2), Duration.ofSeconds(2), mapper);

            assertThat(client.entriesOfParticipant(participant, from, to)).containsExactly(
                    new StatementLedgerEntry(UUID.fromString("00000000-0000-0000-0000-000000000005"), createdAt, contract, milestone, participant, "RELEASE_TO_SELLER",
                            "MILESTONE_PAYMENT", new BigDecimal("123456.70"), remedyDecision));
            assertThat(secret.get()).isEqualTo("bank-test-secret");
            assertThat(query.get()).isEqualTo("participantId=" + participant + "&from=" + from + "&to=" + to);

            // By contract the other party's rows are kept: that is where a seizure of the caller's money is booked.
            assertThat(client.entriesOfContract(contract, from, to)).extracting(StatementLedgerEntry::userId)
                    .containsExactly(participant, UUID.fromString("00000000-0000-0000-0000-000000000010"));
            assertThat(query.get()).isEqualTo("contractId=" + contract + "&from=" + from + "&to=" + to);
        } finally {
            server.stop(0);
        }
    }
}
