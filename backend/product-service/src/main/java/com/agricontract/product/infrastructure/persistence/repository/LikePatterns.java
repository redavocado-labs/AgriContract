package com.agricontract.product.infrastructure.persistence.repository;

import java.util.Locale;

/** "Contains, case-insensitive" filters (#901): a lower-case LIKE pattern with ! as the escape, so % and _ match themselves. */
final class LikePatterns {

    private LikePatterns() {
    }

    /** null or blank → null (no filter). */
    static String contains(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String escaped = text.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + escaped + "%";
    }
}
