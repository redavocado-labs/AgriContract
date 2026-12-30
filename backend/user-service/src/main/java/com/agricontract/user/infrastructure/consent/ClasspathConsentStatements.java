package com.agricontract.user.infrastructure.consent;

import com.agricontract.user.application.port.ConsentStatements;
import com.agricontract.user.domain.model.ConsentStatement;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * consent-statements.json: the table "Câu chữ hiện hành" of design §12, word for word. A new wording is a new entry after
 * the old one, which stays as the text behind the records already given; the last entry of a code is in force. The service
 * does not start when a code has none.
 */
@Component
public class ClasspathConsentStatements implements ConsentStatements {

    private record Entry(ConsentCode code, String statementVersion, String text, String documentUrl) {
    }

    private final Map<ConsentCode, ConsentStatement> active = new EnumMap<>(ConsentCode.class);

    public ClasspathConsentStatements(ObjectMapper objectMapper) {
        try (InputStream file = new ClassPathResource("consent-statements.json").getInputStream()) {
            for (Entry entry : objectMapper.readValue(file, new TypeReference<List<Entry>>() { })) {
                active.put(entry.code(), new ConsentStatement(entry.code(), entry.statementVersion(),
                        sha256(entry.text()), entry.text(), entry.documentUrl()));
            }
        } catch (IOException e) {
            throw new IllegalStateException("consent-statements.json cannot be read", e);
        }
        for (ConsentCode code : ConsentCode.values()) {
            if (!active.containsKey(code)) {
                throw new IllegalStateException("No consent statement for " + code);
            }
        }
    }

    @Override
    public ConsentStatement active(ConsentCode code) {
        return active.get(code);
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
