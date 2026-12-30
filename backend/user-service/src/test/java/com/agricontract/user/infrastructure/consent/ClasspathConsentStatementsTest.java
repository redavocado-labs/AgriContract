package com.agricontract.user.infrastructure.consent;

import com.agricontract.user.domain.model.ConsentStatement;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class ClasspathConsentStatementsTest {

    private final ClasspathConsentStatements statements = new ClasspathConsentStatements(new ObjectMapper());

    /** Design §12 is the only source of the wording: every text is there, word for word, with its version. */
    @Test
    void everyCode_hasTheWordingOfTheDesign_andTheHashOfThatText() throws Exception {
        String design = Files.readString(Path.of(System.getProperty("contracts.directory")).toAbsolutePath()
                .normalize().getParent().resolve("docs/design/user-service-phase2-design.md"));
        for (ConsentCode code : ConsentCode.values()) {
            ConsentStatement statement = statements.active(code);
            assertThat(design).contains("| `" + code + "` | `" + statement.statementVersion() + "` | "
                    + statement.text() + " |");
            assertThat(statement.statementHash()).isEqualTo(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(statement.text().getBytes(StandardCharsets.UTF_8))));
        }
        assertThat(statements.active(ConsentCode.TERMS_OF_USE).documentUrl()).isEqualTo("/terms");
    }
}
