package com.agricontract.pdfsigning;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentSigningKeyTest {

    @TempDir
    Path dir;

    @Test
    void loadsTheFirstKeyEntryAndItsFingerprintFromTheEnvironment() throws Exception {
        Path file = TestKeys.rsa(dir);

        DocumentSigningKey key = DocumentSigningKey.fromEnvironment(Map.of(
                DocumentSigningKey.PATH_VARIABLE, file.toString(),
                DocumentSigningKey.PASSWORD_VARIABLE, TestKeys.PASSWORD));

        byte[] der = key.certificate().getEncoded();
        assertThat(key.fingerprint()).matches("^[A-F0-9]{2}(:[A-F0-9]{2}){31}$")
                .isEqualTo(Fingerprints.sha256Colon(der));
        assertThat(key.fingerprintHex()).matches("^[a-f0-9]{64}$")
                .isEqualTo(key.fingerprint().replace(":", "").toLowerCase());
        assertThat(key.subjectDn()).contains("CN=AgriContract Document Signing Test");
        assertThat(key.commonName()).isEqualTo("AgriContract Document Signing Test");
        assertThat(key.notAfter()).isAfter(key.notBefore());
        assertThat(key.chain()).hasSize(1);
    }

    @Test
    void missingPathVariableStopsStartUpWithTheVariableName() {
        assertThatThrownBy(() -> DocumentSigningKey.fromEnvironment(Map.of()))
                .isInstanceOf(DocumentSigningKeyException.class)
                .hasMessageContaining("DOCUMENT_SIGNING_KEYSTORE_PATH is not set");
    }

    @Test
    void missingPasswordVariableStopsStartUp() throws Exception {
        Path file = TestKeys.rsa(dir);

        assertThatThrownBy(() -> DocumentSigningKey.fromEnvironment(Map.of(
                DocumentSigningKey.PATH_VARIABLE, file.toString())))
                .isInstanceOf(DocumentSigningKeyException.class)
                .hasMessageContaining("DOCUMENT_SIGNING_KEYSTORE_PASSWORD is not set");
    }

    @Test
    void missingFileSaysWhichPath() {
        Path file = dir.resolve("absent.p12");

        assertThatThrownBy(() -> DocumentSigningKey.load(file.toString(), TestKeys.PASSWORD))
                .isInstanceOf(DocumentSigningKeyException.class)
                .hasMessageContaining(file.toString()).hasMessageContaining("does not exist");
    }

    @Test
    void wrongPasswordIsNamed() throws Exception {
        Path file = TestKeys.rsa(dir);

        assertThatThrownBy(() -> DocumentSigningKey.load(file.toString(), "not-the-password"))
                .isInstanceOf(DocumentSigningKeyException.class)
                .hasMessageContaining("wrong DOCUMENT_SIGNING_KEYSTORE_PASSWORD");
    }

    @Test
    void aFileThatIsNotPkcs12IsRefused() throws Exception {
        Path file = Files.writeString(dir.resolve("key.pem"), "-----BEGIN PRIVATE KEY-----\n");

        assertThatThrownBy(() -> DocumentSigningKey.load(file.toString(), TestKeys.PASSWORD))
                .isInstanceOf(DocumentSigningKeyException.class)
                .hasMessageContaining(file.toString());
    }

    @Test
    void expiredCertificateIsRefused() throws Exception {
        Path file = TestKeys.expiredRsa(dir);

        assertThatThrownBy(() -> DocumentSigningKey.load(file.toString(), TestKeys.PASSWORD))
                .isInstanceOf(DocumentSigningKeyException.class)
                .hasMessageContaining("is valid only from");
    }
}
