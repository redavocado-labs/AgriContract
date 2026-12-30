package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.OrganizationType;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Whether the holder name a bank returned is the organization (design §10.6c, D142). Banks print names in capitals
 * without diacritics ("CTY CA PHE DAK LAK"), so case, diacritics, punctuation and spacing are ignored; an abbreviation
 * is a difference, which the OPERATOR judges. The account of a household business is in its owner's name.
 */
public final class AccountHolder {

    private AccountHolder() {
    }

    /** null when there is no holder name, or no name to compare it with. ownerName counts for a HOUSEHOLD only. */
    public static Boolean matches(String holderName, OrganizationType type, String legalName, String ownerName) {
        String owner = type == OrganizationType.HOUSEHOLD ? ownerName : null;
        if (isBlank(holderName) || (isBlank(legalName) && isBlank(owner))) {
            return null;
        }
        String holder = normalized(holderName);
        return !holder.isEmpty() && (holder.equals(normalized(legalName)) || holder.equals(normalized(owner)));
    }

    private static boolean isBlank(String name) {
        return name == null || name.isBlank();
    }

    private static String normalized(String name) {
        if (name == null) {
            return "";
        }
        return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replace('đ', 'd')
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
