package com.agricontract.escrow.infrastructure.bank;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.exception.BankLedgerUnavailableException;
import com.agricontract.escrow.application.port.BankLedgerReader;
import com.agricontract.escrow.domain.model.LedgerEntryView;
import com.agricontract.eventing.correlation.CorrelationIds;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * bank-service getInternalLedgerEntries over HTTP, authenticated with
 * X-Internal-Secret. Anything but a readable 200 is BankLedgerUnavailableException (retryable).
 */
@Component
public class HttpBankLedgerReader implements BankLedgerReader {

    private static final Pattern LEDGER_CODE = Pattern.compile("[A-Z_]+");

    private final HttpClient client;
    private final URI baseUri;
    private final String internalSecret;
    private final Duration readTimeout;
    private final ObjectMapper objectMapper;

    public HttpBankLedgerReader(@Value("${bank-service.url}") String baseUrl,
                                @Value("${service.internal-secret}") String internalSecret,
                                @Value("${bank-service.connect-timeout:PT5S}") Duration connectTimeout,
                                @Value("${bank-service.read-timeout:PT10S}") Duration readTimeout,
                                ObjectMapper objectMapper) {
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).version(HttpClient.Version.HTTP_1_1)
                .build();
        this.baseUri = URI.create(baseUrl.endsWith("/") ? baseUrl : baseUrl + "/");
        this.internalSecret = internalSecret;
        this.readTimeout = readTimeout;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<LedgerEntryView> entriesOf(String contractId) {
        return read("contractId=" + encode(contractId), entry -> {
            JsonNode milestone = entry.get("milestoneId");
            return new LedgerEntryView(required(entry, "entryType"), required(entry, "fundType"),
                    milestone == null || milestone.isNull() ? null : milestone.asText().toLowerCase(),
                    new BigDecimal(required(entry, "amount")));
        });
    }

    @Override
    public List<StatementLedgerEntry> entriesOfParticipant(UUID participantId, Instant from, Instant to) {
        return statementEntries("participantId=" + participantId, from, to).stream()
                .filter(entry -> participantId.equals(entry.userId()))
                .toList();
    }

    @Override
    public List<StatementLedgerEntry> entriesOfContract(UUID contractId, Instant from, Instant to) {
        return statementEntries("contractId=" + contractId, from, to).stream()
                .filter(entry -> contractId.equals(entry.contractId()))
                .toList();
    }

    private List<StatementLedgerEntry> statementEntries(String filter, Instant from, Instant to) {
        String query = filter + "&from=" + encode(from.toString()) + "&to=" + encode(to.toString());
        return read(query, entry -> new StatementLedgerEntry(
                UUID.fromString(required(entry, "entryId")),
                Instant.parse(required(entry, "createdAt")),
                UUID.fromString(required(entry, "contractId")),
                nullableUuid(entry, "milestoneId"),
                UUID.fromString(required(entry, "userId")),
                ledgerCode(entry, "entryType"),
                ledgerCode(entry, "fundType"),
                new BigDecimal(required(entry, "amount")),
                nullableUuid(entry, "remedyDecisionId")));
    }

    private <T> List<T> read(String query, Function<JsonNode, T> parseEntry) {
        HttpRequest request = CorrelationIds.forward(HttpRequest.newBuilder(baseUri.resolve("internal/v1/bank/ledger?" + query)))
                .timeout(readTimeout)
                .header("X-Internal-Secret", internalSecret)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new BankLedgerUnavailableException("bank ledger read failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BankLedgerUnavailableException("bank ledger read interrupted", e);
        }
        if (response.statusCode() != 200) {
            throw new BankLedgerUnavailableException("bank ledger read answered " + response.statusCode(), null);
        }
        try {
            JsonNode body = objectMapper.readTree(response.body());
            if (body == null || !body.isArray()) {
                throw new IllegalArgumentException("not an array");
            }
            List<T> entries = new ArrayList<>();
            for (JsonNode entry : body) {
                entries.add(parseEntry.apply(entry));
            }
            return entries;
        } catch (IOException | RuntimeException e) {
            throw new BankLedgerUnavailableException("bank ledger body is unreadable: " + e.getMessage(), e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static UUID nullableUuid(JsonNode entry, String field) {
        JsonNode value = entry.get(field);
        return value == null || value.isNull() ? null : UUID.fromString(value.asText());
    }

    private static String ledgerCode(JsonNode entry, String field) {
        String value = required(entry, field);
        if (!LEDGER_CODE.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " is not a ledger code");
        }
        return value;
    }

    private static String required(JsonNode entry, String field) {
        JsonNode value = entry.get(field);
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException(field + " missing");
        }
        return value.asText();
    }
}
