package com.agricontract.user.infrastructure.bank;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.agricontract.user.application.exception.BankAccountNotFoundException;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.port.BankAccountNames;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * POST /internal/v1/bank/account-name-lookups (golden-flow-api.yaml lookupBankAccountHolder, #797). Only a 404 that
 * says ACCOUNT_NOT_FOUND means the bank has no such account: any other answer, a 404 for a missing route included, is
 * the bank being unavailable. Logs carry the status only, never the account.
 */
@Slf4j
@Component
public class HttpBankAccountNames implements BankAccountNames {

    static final String PATH = "/internal/v1/bank/account-name-lookups";
    static final int CONNECT_TIMEOUT_MS = 1000;
    static final int READ_TIMEOUT_MS = 5000;
    // user.organization_bank_account_set and the columns take at most 200
    private static final int MAX_NAME_LENGTH = 200;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public HttpBankAccountNames(RestClient.Builder builder, @Value("${bank-service.url}") String baseUrl,
                                @Value("${service.internal-secret}") String internalSecret,
                                ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        requestFactory.setReadTimeout(READ_TIMEOUT_MS);
        this.restClient = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .build();
        this.objectMapper = objectMapper;
    }

    private record Answer(int status, byte[] body) {
    }

    @Override
    public Optional<String> holderOf(String bankCode, String accountNumber, String expectedHolderName) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("bankCode", bankCode);
        body.put("accountNumber", accountNumber);
        body.put("expectedHolderName", expectedHolderName == null ? null
                : expectedHolderName.substring(0, Math.min(MAX_NAME_LENGTH, expectedHolderName.length())));
        Answer answer;
        try {
            answer = restClient.post().uri(PATH).contentType(MediaType.APPLICATION_JSON).body(body)
                    .exchange((request, response) ->
                            new Answer(response.getStatusCode().value(), response.getBody().readAllBytes()));
        } catch (RestClientException e) {
            log.warn("event=bank_service_unavailable operation=lookupBankAccountHolder reason={}",
                    e.getClass().getSimpleName());
            throw new DependencyUnavailableException("bank-service lookupBankAccountHolder failed", e);
        }
        if (answer.status() == 404
                && BankAccountNotFoundException.CODE.equals(json(answer).path("code").asText())) {
            return Optional.empty();
        }
        String holder = answer.status() == 200 ? json(answer).path("accountHolderName").asText("").trim() : "";
        if (holder.isEmpty() || holder.length() > MAX_NAME_LENGTH) {
            log.warn("event=bank_service_unexpected_answer operation=lookupBankAccountHolder status={}",
                    answer.status());
            throw new DependencyUnavailableException("bank-service lookupBankAccountHolder answered "
                    + answer.status() + " outside its contract");
        }
        return Optional.of(holder);
    }

    // An unreadable body is an empty object, which is outside the contract for every status.
    private JsonNode json(Answer answer) {
        try {
            JsonNode node = objectMapper.readTree(answer.body());
            return node == null ? objectMapper.createObjectNode() : node;
        } catch (IOException e) {
            return objectMapper.createObjectNode();
        }
    }
}
