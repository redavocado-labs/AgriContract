package com.agricontract.escrow.infrastructure.config;

import com.agricontract.pdfsigning.DocumentSigningKey;
import com.agricontract.pdfsigning.PdfSigner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** The platform PDF signing key (hash-chain §4.7, D154), loaded at start-up: without it the service does not start. */
@Configuration
public class DocumentSigningConfig {

    @Bean
    PdfSigner pdfSigner(@Value("${document-signing.keystore-path:}") String path,
                        @Value("${document-signing.keystore-password:}") String password, Clock clock) {
        return new PdfSigner(DocumentSigningKey.load(path, password), clock);
    }
}
