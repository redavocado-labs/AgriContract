package com.agricontract.user.application.service;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * The single-use token of a notice's revoke link (design §10.5): 32 random bytes, URL-safe. Only its SHA-256 is
 * stored, so a leaked table gives no working link.
 */
public final class NoticeTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private NoticeTokens() {
    }

    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String token) {
        return RequestFingerprint.of(token);
    }
}
