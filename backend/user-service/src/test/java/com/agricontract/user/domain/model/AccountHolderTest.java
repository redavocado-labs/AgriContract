package com.agricontract.user.domain.model;

import org.junit.jupiter.api.Test;

import static com.agricontract.user.domain.model.vo.OrganizationType.ENTERPRISE;
import static com.agricontract.user.domain.model.vo.OrganizationType.HOUSEHOLD;
import static org.assertj.core.api.Assertions.assertThat;

class AccountHolderTest {

    @Test
    void ignoresCaseDiacriticsPunctuationAndSpaces_butNotAnotherName() {
        assertThat(AccountHolder.matches("CTY  CA PHE DAK LAK", ENTERPRISE, "Cty. Cà phê Đắk Lắk", null)).isTrue();
        assertThat(AccountHolder.matches("CONG TY CA PHE DAK LAK", ENTERPRISE, "Cty Cà phê Đắk Lắk", null)).isFalse();
        assertThat(AccountHolder.matches("...", ENTERPRISE, "Cty A", null)).isFalse();
    }

    @Test
    void theOwnersNameCounts_forAHouseholdOnly() {
        assertThat(AccountHolder.matches("NGUYEN VAN HUNG", HOUSEHOLD, "Hộ KD Hùng", "Nguyễn Văn Hùng")).isTrue();
        assertThat(AccountHolder.matches("NGUYEN VAN HUNG", ENTERPRISE, "Cty Hùng", "Nguyễn Văn Hùng")).isFalse();
    }

    @Test
    void nothingToCompare_isNull() {
        assertThat(AccountHolder.matches(null, ENTERPRISE, "Cty A", null)).isNull();
        assertThat(AccountHolder.matches("CTY A", ENTERPRISE, " ", "Hùng")).isNull();
    }
}
