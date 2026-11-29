package com.agricontract.bank.infrastructure.security;

import com.agricontract.bank.application.port.TransactionRunner;
import com.agricontract.bank.application.port.VerifierKeyLookup;
import com.agricontract.bank.infrastructure.messaging.OutboxSecurityEventPublisher;
import com.agricontract.bank.infrastructure.persistence.JdbcVerifierStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Component
public class GenesisVerifierKey implements ApplicationRunner, VerifierKeyLookup {
    private static final String BEGIN = "-----BEGIN PUBLIC KEY-----";
    private static final String END = "-----END PUBLIC KEY-----";

    private final JdbcVerifierStore store;
    private final TransactionRunner transactions;
    private final OutboxSecurityEventPublisher events;
    private final Clock clock;
    private final VerifierKey key;
    private final String fingerprint;
    private final String contactEmail;

    public GenesisVerifierKey(JdbcVerifierStore store, TransactionRunner transactions,
                              OutboxSecurityEventPublisher events, Clock clock,
                              @Value("${bank.external-verifier.genesis-public-key}") String pem,
                              @Value("${bank.external-verifier.org-id}") String orgId,
                              @Value("${bank.external-verifier.contact-email}") String contactEmail,
                              @Value("${bank.external-verifier.admin-email}") String adminEmail) {
        this.store = store;
        this.transactions = transactions;
        this.events = events;
        this.clock = clock;
        this.contactEmail = contactEmail;

        if (pem.isBlank()) {
            key = null;
            fingerprint = null;
            return;
        }
        if (orgId.isBlank() || orgId.length() > 255 || !email(contactEmail) || !email(adminEmail)) {
            throw new IllegalArgumentException("An External Verifier key requires an org ID and both contact emails");
        }
        try {
            ECPublicKey publicKey = parsePublicKey(pem.strip());
            key = new VerifierKey(publicKey, orgId);
            fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded()));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalArgumentException("EXTERNAL_VERIFIER_PUBLIC_KEY must be a P-256 public key in PEM format");
        }
    }

    @Override
    public void run(ApplicationArguments args) {
        if (key != null) {
            transactions.inTransaction(() -> {
                store.lockExclusively();
                byte[] encoded = key.publicKey().getEncoded();
                if (!store.hasKey(fingerprint, encoded)) {
                    var now = clock.instant();
                    store.insertKey(fingerprint, encoded, key.orgId(), now);
                    events.keyRegistered(fingerprint, contactEmail, now);
                }
            });
        }
    }

    @Override
    public Optional<VerifierKey> find(String keyId) {
        // Pin trust to deployment configuration. A row inserted at runtime cannot authorize a new key.
        if (!keyId.equals(fingerprint) || !store.hasKey(fingerprint, key.publicKey().getEncoded())) {
            return Optional.empty();
        }
        return Optional.of(key);
    }

    private static ECPublicKey parsePublicKey(String pem) throws GeneralSecurityException {
        if (!pem.startsWith(BEGIN) || !pem.endsWith(END)) {
            throw new IllegalArgumentException("Invalid PEM boundaries");
        }
        String body = pem.substring(BEGIN.length(), pem.length() - END.length()).replaceAll("\\s", "");
        byte[] encoded = Base64.getDecoder().decode(body);
        ECPublicKey key = (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(encoded));
        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec p256 = parameters.getParameterSpec(ECParameterSpec.class);
        ECParameterSpec actual = key.getParams();
        if (!p256.getCurve().equals(actual.getCurve()) || !p256.getGenerator().equals(actual.getGenerator())
                || !p256.getOrder().equals(actual.getOrder()) || p256.getCofactor() != actual.getCofactor()) {
            throw new IllegalArgumentException("Invalid verifier key curve");
        }
        return key;
    }

    private static boolean email(String value) {
        return value.matches("[^\\s@]+@[^\\s@]+");
    }
}
