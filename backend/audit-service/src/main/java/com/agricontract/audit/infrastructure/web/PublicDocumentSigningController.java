package com.agricontract.audit.infrastructure.web;

import com.agricontract.audit.application.usecase.GetDocumentSigningCertificateUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** getDocumentSigningCertificate (golden-flow-api, security: []): no caller identity, so GatewayIdentityFilter skips it. */
@RestController
@RequiredArgsConstructor
public class PublicDocumentSigningController {
    static final String PATH = "/api/v1/public/document-signing-certificate";

    private final GetDocumentSigningCertificateUseCase certificates;

    @GetMapping(PATH)
    public AuditResponses.DocumentSigningCertificate certificate() {
        return AuditResponses.DocumentSigningCertificate.of(certificates.execute());
    }
}
