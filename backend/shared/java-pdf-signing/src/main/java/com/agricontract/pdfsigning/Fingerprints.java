package com.agricontract.pdfsigning;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 certificate fingerprints in the two forms the platform uses. */
public final class Fingerprints {

    private Fingerprints() {
    }

    /** {@code AB:CD:...}, 32 pairs: what Adobe/Foxit and openssl show, and what the contracts carry. */
    public static String sha256Colon(byte[] der) {
        return HexFormat.ofDelimiter(":").withUpperCase().formatHex(sha256(der));
    }

    /** 64 lowercase hex characters: the audit chain's hash form. */
    public static String sha256Hex(byte[] der) {
        return HexFormat.of().formatHex(sha256(der));
    }

    static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from the JDK", e);
        }
    }
}
