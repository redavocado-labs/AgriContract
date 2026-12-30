package com.agricontract.user.domain.model.vo;

import java.util.regex.Pattern;

/**
 * What a trading account says about itself beside its contact data (#911); every part may be null. fullName is the
 * person (D132), taxCode and businessType are declared at registration, province and about are edited freely.
 */
public record ProfileDetails(String fullName, String taxCode, BusinessType businessType, String province,
                             String about) {

    public static final ProfileDetails NONE = new ProfileDetails(null, null, null, null, null);
    private static final Pattern TAX_CODE = Pattern.compile("^[0-9]{10}(-[0-9]{3})?$");

    public ProfileDetails {
        fullName = trimmed(fullName);
        province = trimmed(province);
        about = trimmed(about);
    }

    /** As declared at registration: a COMPANY or COOPERATIVE needs its tax code. */
    public static ProfileDetails declared(String fullName, String taxCode, BusinessType businessType) {
        if (taxCode != null && !TAX_CODE.matcher(taxCode).matches()) {
            throw new IllegalArgumentException("taxCode must be 10 digits, optionally followed by -NNN");
        }
        if (taxCode == null && businessType != null && businessType.needsTaxCode()) {
            throw new IllegalArgumentException("taxCode is required for a " + businessType);
        }
        return new ProfileDetails(fullName, taxCode, businessType, null, null);
    }

    public ProfileDetails withProvince(String value) {
        return new ProfileDetails(fullName, taxCode, businessType, value, about);
    }

    public ProfileDetails withAbout(String value) {
        return new ProfileDetails(fullName, taxCode, businessType, province, value);
    }

    private static String trimmed(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
