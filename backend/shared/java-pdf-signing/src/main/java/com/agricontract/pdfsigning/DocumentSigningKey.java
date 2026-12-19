package com.agricontract.pdfsigning;

import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The one platform key that signs every PDF leaving AgriContract (hash-chain §4.7, D154): the first private key entry
 * of a PKCS#12 file whose path and password come from the environment, never from the repository or the image.
 * Anything wrong (variable missing, file missing, wrong password, no key entry, certificate outside its validity)
 * throws {@link DocumentSigningKeyException} with a message that says what to fix, so the service does not start.
 */
public final class DocumentSigningKey {

    public static final String PATH_VARIABLE = "DOCUMENT_SIGNING_KEYSTORE_PATH";
    public static final String PASSWORD_VARIABLE = "DOCUMENT_SIGNING_KEYSTORE_PASSWORD";

    private final PrivateKey privateKey;
    private final List<X509Certificate> chain;
    private final String fingerprint;
    private final String fingerprintHex;

    private DocumentSigningKey(PrivateKey privateKey, List<X509Certificate> chain) {
        this.privateKey = privateKey;
        this.chain = List.copyOf(chain);
        byte[] der = encoded(chain.getFirst());
        this.fingerprint = Fingerprints.sha256Colon(der);
        this.fingerprintHex = Fingerprints.sha256Hex(der);
    }

    /** Reads {@value #PATH_VARIABLE} and {@value #PASSWORD_VARIABLE} from {@code environment} (e.g. System.getenv()). */
    public static DocumentSigningKey fromEnvironment(Map<String, String> environment) {
        return load(environment.get(PATH_VARIABLE), environment.get(PASSWORD_VARIABLE));
    }

    public static DocumentSigningKey load(String path, String password) {
        if (path == null || path.isBlank()) {
            throw new DocumentSigningKeyException(PATH_VARIABLE + " is not set: point it at the platform PKCS#12 "
                    + "signing key (backend/scripts/generate-document-signing-key.sh makes one)");
        }
        if (password == null || password.isEmpty()) {
            throw new DocumentSigningKeyException(PASSWORD_VARIABLE + " is not set");
        }
        char[] secret = password.toCharArray();
        try {
            KeyStore store = read(Path.of(path), secret);
            for (String alias : Collections.list(store.aliases())) {
                if (store.isKeyEntry(alias)) {
                    PrivateKey key = (PrivateKey) store.getKey(alias, secret);
                    return checked(key, x509(store.getCertificateChain(alias), path));
                }
            }
            throw new DocumentSigningKeyException("No private key entry in " + path);
        } catch (UnrecoverableKeyException e) {
            throw new DocumentSigningKeyException("Cannot read the private key in " + path + ": wrong "
                    + PASSWORD_VARIABLE + "?", e);
        } catch (GeneralSecurityException e) {
            throw new DocumentSigningKeyException("Cannot read the signing key in " + path, e);
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    private static KeyStore read(Path path, char[] password) throws GeneralSecurityException {
        try (InputStream in = Files.newInputStream(path)) {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(in, password);
            return store;
        } catch (NoSuchFileException e) {
            throw new DocumentSigningKeyException(PATH_VARIABLE + " points at " + path + ", which does not exist", e);
        } catch (IOException e) {
            // PKCS#12 reports a wrong password as an IOException whose cause is UnrecoverableKeyException.
            String hint = e.getCause() instanceof UnrecoverableKeyException
                    ? ": wrong " + PASSWORD_VARIABLE + "?" : ": not a PKCS#12 file?";
            throw new DocumentSigningKeyException("Cannot open " + path + hint, e);
        }
    }

    private static List<X509Certificate> x509(Certificate[] chain, String path) {
        if (chain == null || chain.length == 0) {
            throw new DocumentSigningKeyException("The key entry in " + path + " has no certificate");
        }
        return Arrays.stream(chain).map(certificate -> {
            if (!(certificate instanceof X509Certificate x509)) {
                throw new DocumentSigningKeyException("The key entry in " + path + " has a non-X.509 certificate");
            }
            return x509;
        }).toList();
    }

    private static DocumentSigningKey checked(PrivateKey key, List<X509Certificate> chain) {
        X509Certificate certificate = chain.getFirst();
        try {
            certificate.checkValidity();
        } catch (CertificateExpiredException | CertificateNotYetValidException e) {
            throw new DocumentSigningKeyException("The signing certificate " + certificate.getSubjectX500Principal()
                    + " is valid only from " + certificate.getNotBefore().toInstant() + " to "
                    + certificate.getNotAfter().toInstant(), e);
        }
        String algorithm = key.getAlgorithm();
        if (!"RSA".equals(algorithm) && !"EC".equals(algorithm)) {
            throw new DocumentSigningKeyException("Unsupported signing key algorithm " + algorithm + " (RSA or EC)");
        }
        return new DocumentSigningKey(key, chain);
    }

    private static byte[] encoded(X509Certificate certificate) {
        try {
            return certificate.getEncoded();
        } catch (CertificateEncodingException e) {
            throw new DocumentSigningKeyException("Cannot encode the signing certificate", e);
        }
    }

    PrivateKey privateKey() {
        return privateKey;
    }

    /** JCA signature algorithm for this key. */
    String signatureAlgorithm() {
        return "RSA".equals(privateKey.getAlgorithm()) ? "SHA256withRSA" : "SHA256withECDSA";
    }

    /** The signing certificate first, then whatever chain the PKCS#12 holds. */
    public List<X509Certificate> chain() {
        return chain;
    }

    public X509Certificate certificate() {
        return chain.getFirst();
    }

    /** SHA-256 of the certificate, {@code AB:CD:...}: the form the contracts and the public page show. */
    public String fingerprint() {
        return fingerprint;
    }

    /** Same SHA-256 as 64 lowercase hex characters. */
    public String fingerprintHex() {
        return fingerprintHex;
    }

    public String subjectDn() {
        return certificate().getSubjectX500Principal().getName();
    }

    /** The certificate's CN (the signer name a PDF reader shows); the whole DN when there is no CN. */
    public String commonName() {
        X500Name name = X500Name.getInstance(certificate().getSubjectX500Principal().getEncoded());
        RDN[] cn = name.getRDNs(BCStyle.CN);
        return cn.length == 0 ? subjectDn() : IETFUtils.valueToString(cn[0].getFirst().getValue());
    }

    public Instant notBefore() {
        return certificate().getNotBefore().toInstant();
    }

    public Instant notAfter() {
        return certificate().getNotAfter().toInstant();
    }
}
