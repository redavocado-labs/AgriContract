package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.usecase.DeclineInspectionAssignment;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class InspectionAssignmentDeclineController {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final DeclineInspectionAssignment assignments;
    public InspectionAssignmentDeclineController(DeclineInspectionAssignment assignments) { this.assignments = assignments; }

    @PostMapping(value = "/api/v1/inspector/assignments/{commissionId}/decline", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@PathVariable String commissionId, @RequestBody String body, HttpServletRequest request) {
        var keys = Collections.list(request.getHeaders("Idempotency-Key"));
        if (keys.size() != 1) throw invalid();
        String reason;
        try {
            var json = JSON.readTree(body);
            if (json == null || !json.isObject() || json.size() != 1 || !json.path("reason").isTextual()) throw invalid();
            reason = json.get("reason").textValue();
        } catch (IOException failure) { throw invalid(); }
        assignments.decline(commissionId, keys.getFirst(), reason);
    }

    private static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR"); }
}
