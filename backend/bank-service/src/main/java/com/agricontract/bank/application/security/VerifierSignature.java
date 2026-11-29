package com.agricontract.bank.application.security;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

public final class VerifierSignature {
    private VerifierSignature() {}

    public static boolean verifies(PublicKey key, Map<String, String> payload, String base64UrlSignature) {
        try {
            byte[] signature = Base64.getUrlDecoder().decode(base64UrlSignature);
            if (signature.length != 64) {
                return false;
            }
            Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
            verifier.initVerify(key);
            verifier.update(canonicalJson(payload).getBytes(StandardCharsets.UTF_8));
            return verifier.verify(signature);
        } catch (IllegalArgumentException | SignatureException e) {
            return false;
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Could not initialize ES256 verification", e);
        }
    }

    /** RFC 8785 for an object whose property names and values are Unicode strings. */
    private static String canonicalJson(Map<String, String> payload) {
        StringBuilder json = new StringBuilder("{");
        for (var field : new TreeMap<>(payload).entrySet()) {
            if (json.length() > 1) {
                json.append(',');
            }
            appendString(json, field.getKey());
            json.append(':');
            appendString(json, field.getValue());
        }
        return json.append('}').toString();
    }

    private static void appendString(StringBuilder json, String value) {
        json.append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\b' -> json.append("\\b");
                case '\t' -> json.append("\\t");
                case '\n' -> json.append("\\n");
                case '\f' -> json.append("\\f");
                case '\r' -> json.append("\\r");
                default -> {
                    if (ch < 0x20) {
                        json.append("\\u00").append(HexFormat.of().toHexDigits((byte) ch));
                    } else {
                        json.append(ch);
                    }
                }
            }
        }
        json.append('"');
    }
}
