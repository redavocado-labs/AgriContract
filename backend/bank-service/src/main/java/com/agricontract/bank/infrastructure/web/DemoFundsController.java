package com.agricontract.bank.infrastructure.web;

import com.agricontract.bank.application.usecase.SetDemoInsufficientFundsUseCase;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.regex.Pattern;

/**
 * setDemoInsufficientFunds (D122, bank design §3.6). Registered only when bank.demo-controls.enabled=true, so the path
 * is a plain 404 everywhere else. /internal/** already requires X-Internal-Secret (InternalSecretFilter). The body is
 * read as text so a malformed or extra-field body is the same 400 VALIDATION_ERROR as a missing field.
 */
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "bank.demo-controls", name = "enabled", havingValue = "true")
public class DemoFundsController {

    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final SetDemoInsufficientFundsUseCase setInsufficientFunds;
    private final ObjectMapper json;

    @PutMapping("/internal/v1/bank/demo/insufficient-funds/{userId}")
    public ResponseEntity<Void> setDemoInsufficientFunds(@PathVariable String userId,
                                                         @RequestBody(required = false) String body) {
        if (!UUID.matcher(userId).matches()) {
            throw new InvalidDemoRequestException("userId is not a UUID");
        }
        setInsufficientFunds.execute(userId.toLowerCase(), insufficient(body));
        return ResponseEntity.noContent().build();
    }

    private boolean insufficient(String body) {
        JsonNode node;
        try {
            node = body == null ? null : json.readTree(body);
        } catch (JsonProcessingException e) {
            throw new InvalidDemoRequestException("Body is not valid JSON");
        }
        if (node == null || !node.isObject() || node.size() != 1 || !node.path("insufficient").isBoolean()) {
            throw new InvalidDemoRequestException("Body must be {\"insufficient\": true|false}");
        }
        return node.get("insufficient").booleanValue();
    }
}
