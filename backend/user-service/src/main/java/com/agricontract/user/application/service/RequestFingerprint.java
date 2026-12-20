package com.agricontract.user.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

// SHA-256 (lower-case hex) of the request parts, for IdempotencyStore. Parts are joined with a separator no part
// can contain, so ("a b", "c") and ("a", "b c") differ.
public final class RequestFingerprint {
    private static final String SEPARATOR = "\u0000";

    private RequestFingerprint() {
    }

    public static String of(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(String.join(SEPARATOR, parts)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
