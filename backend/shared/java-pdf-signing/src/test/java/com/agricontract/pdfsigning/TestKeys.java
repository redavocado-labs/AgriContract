package com.agricontract.pdfsigning;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Self-signed PKCS#12 files made per test run, like backend/scripts/generate-document-signing-key.sh does. */
final class TestKeys {

    static final String PASSWORD = "test-only-keystore-password";

    private TestKeys() {
    }

    static Path rsa(Path dir) throws Exception {
        return write(dir, "RSA", 2048, "SHA256withRSA", Instant.now().minus(Duration.ofDays(1)),
                Instant.now().plus(Duration.ofDays(3650)));
    }

    static Path ec(Path dir) throws Exception {
        return write(dir, "EC", 256, "SHA256withECDSA", Instant.now().minus(Duration.ofDays(1)),
                Instant.now().plus(Duration.ofDays(3650)));
    }

    static Path expiredRsa(Path dir) throws Exception {
        return write(dir, "RSA", 2048, "SHA256withRSA", Instant.now().minus(Duration.ofDays(20)),
                Instant.now().minus(Duration.ofDays(10)));
    }

    private static Path write(Path dir, String algorithm, int size, String signatureAlgorithm, Instant from,
                              Instant to) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance(algorithm);
        generator.initialize(size);
        KeyPair pair = generator.generateKeyPair();
        X500Name name = new X500Name("CN=AgriContract Document Signing Test,O=AgriContract,C=VN");
        X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(name, BigInteger.valueOf(System.nanoTime()), Date.from(from),
                        Date.from(to), name, pair.getPublic())
                        .addExtension(Extension.keyUsage, true,
                                new KeyUsage(KeyUsage.digitalSignature | KeyUsage.nonRepudiation))
                        .build(new JcaContentSignerBuilder(signatureAlgorithm).build(pair.getPrivate())));
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry("agricontract-document-signing", pair.getPrivate(), PASSWORD.toCharArray(),
                new Certificate[]{certificate});
        Path file = Files.createTempFile(dir, "signing-", ".p12");
        try (OutputStream out = Files.newOutputStream(file)) {
            store.store(out, PASSWORD.toCharArray());
        }
        return file;
    }
}
