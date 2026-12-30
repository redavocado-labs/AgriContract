package com.agricontract.user.domain.model.vo;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConsentCodeTest {

    private static final String ID = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";

    @Test
    void eachCode_takesOnlyItsOwnScope() {
        assertThat(ConsentCode.TERMS_OF_USE.requireScope(ConsentScopeType.PLATFORM, "platform")).isEqualTo("platform");
        assertThat(ConsentCode.TAX_LOOKUP.requireScope(ConsentScopeType.ORGANIZATION_APPLICATION, "0312345678-001"))
                .isEqualTo("0312345678-001");
        assertThat(ConsentCode.LISTING_AUTO_INTRODUCTION.requireScope(ConsentScopeType.LISTING, ID.toUpperCase()))
                .isEqualTo(ID);

        refused(ConsentCode.RFQ_AUTO_INTRODUCTION, ConsentScopeType.LISTING, ID);
        refused(ConsentCode.RFQ_AUTO_INTRODUCTION, ConsentScopeType.PLATFORM, "platform");
        refused(ConsentCode.TERMS_OF_USE, ConsentScopeType.PLATFORM, ID);
        refused(ConsentCode.TAX_LOOKUP, ConsentScopeType.ORGANIZATION_APPLICATION, "123");
        refused(ConsentCode.SHARE_ORIGINAL_DOCUMENTS, ConsentScopeType.CONTRACT, "1-1-1-1-1");
        refused(ConsentCode.SHARE_ORIGINAL_DOCUMENTS, ConsentScopeType.CONTRACT, null);
    }

    private static void refused(ConsentCode code, ConsentScopeType type, String id) {
        assertThatThrownBy(() -> code.requireScope(type, id)).isInstanceOf(IllegalArgumentException.class);
    }
}
