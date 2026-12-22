package com.agricontract.audit.infrastructure.web;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.exception.SigningCertificateUnavailableException;
import com.agricontract.audit.application.usecase.GetDocumentSigningCertificateUseCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** GET /api/v1/public/document-signing-certificate (security: []): no gateway identity, 200 or 503. */
class PublicDocumentSigningControllerTest {
    private static final String FINGERPRINT = String.join(":", Collections.nCopies(32, "AB"));
    private static final String PEM = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----\n";

    private final GetDocumentSigningCertificateUseCase useCase = mock(GetDocumentSigningCertificateUseCase.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new PublicDocumentSigningController(useCase))
            .setControllerAdvice(new AuditExceptionHandler())
            .addFilters(new GatewayIdentityFilter("test-gateway-secret", new ObjectMapper().findAndRegisterModules()))
            .build();

    @Test
    void anyoneGetsTheCertificate_withoutGatewayHeaders() throws Exception {
        when(useCase.execute()).thenReturn(new GetDocumentSigningCertificateUseCase.Published(
                new DocumentSigningCertificate(FINGERPRINT, "ab".repeat(32), "CN=AgriContract Document Signing",
                        Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2036-12-01T00:00:00Z"), PEM),
                "f".repeat(64)));

        mvc.perform(get(PublicDocumentSigningController.PATH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.certificatePem").value(PEM))
                .andExpect(jsonPath("$.sha256Fingerprint").value(FINGERPRINT))
                .andExpect(jsonPath("$.validFrom").value("2026-12-01T00:00:00Z"))
                .andExpect(jsonPath("$.validTo").value("2036-12-01T00:00:00Z"))
                .andExpect(jsonPath("$.registeredRecordHash").value("f".repeat(64)))
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void aCertificateTheChainDoesNotHold_is503() throws Exception {
        when(useCase.execute()).thenThrow(new SigningCertificateUnavailableException("not the one"));

        mvc.perform(get(PublicDocumentSigningController.PATH)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SIGNING_CERTIFICATE_UNAVAILABLE"));
    }
}
