package com.agricontract.audit.infrastructure.web;

import com.agricontract.audit.application.exception.AuditTrailNotFoundException;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
public class AuditHashController {

    static final String PATH = "/api/v1/security/audit-hash";

    private final AuditRecordRepository records;
    private final byte[] apiKey;

    public AuditHashController(AuditRecordRepository records, @Value("${audit.external-verifier.api-key}") String apiKey) {
        if (!StringUtils.hasText(apiKey)) {
            throw new IllegalStateException("AUDIT_EXTERNAL_VERIFIER_API_KEY must be set");
        }
        this.records = records;
        this.apiKey = apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping(PATH)
    public AuditHashResponse auditHash(@RequestParam(required = false) String contractId, HttpServletRequest request) {
        String supplied = GatewayIdentityFilter.single(request, "X-Api-Key");
        if (supplied == null || !MessageDigest.isEqual(apiKey, supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new AuditApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid verifier API key");
        }
        String id = AuditTrailController.uuid(contractId);
        String hash = records.latestHash(SubjectType.CONTRACT, id)
                .orElseThrow(() -> new AuditTrailNotFoundException(id));
        return new AuditHashResponse(id, hash);
    }

    record AuditHashResponse(String contractId, String recordHash) {
    }
}
