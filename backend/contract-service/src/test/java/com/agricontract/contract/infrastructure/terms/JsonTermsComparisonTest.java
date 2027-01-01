package com.agricontract.contract.infrastructure.terms;

import com.agricontract.contract.application.dto.ContractReadViews.TermsChange;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsonTermsComparisonTest {
    private final JsonTermsComparison comparison = new JsonTermsComparison();

    @Test
    void eachChangedValue_isNamedByItsPointer() {
        assertThat(comparison.changes("{\"a\":1,\"b\":{\"c\":\"x\",\"d\":true},\"e\":null}",
                "{\"a\":1.5,\"b\":{\"c\":\"x\",\"d\":false},\"e\":\"y\"}")).containsExactly(
                new TermsChange("/a", "1", "1.5"), new TermsChange("/b/d", "true", "false"),
                new TermsChange("/e", null, "y"));
    }

    @Test
    void anAddedOrRemovedListItem_hasNullOnOneSide_valueByValue() {
        assertThat(comparison.changes("{\"m\":[{\"q\":10}]}", "{\"m\":[{\"q\":6},{\"q\":4,\"d\":\"2027-06-10\"}]}"))
                .containsExactly(new TermsChange("/m/0/q", "10", "6"), new TermsChange("/m/1/d", null, "2027-06-10"),
                        new TermsChange("/m/1/q", null, "4"));
        assertThat(comparison.changes("{\"m\":[1,2]}", "{\"m\":[1]}")).containsExactly(
                new TermsChange("/m/1", "2", null));
    }

    @Test
    void sameTerms_giveNoChange_andAbsentEqualsNull() {
        assertThat(comparison.changes("{\"a\":{\"b\":1},\"n\":null}", "{\"a\":{\"b\":1}}")).isEmpty();
    }

    @Test
    void aNameWithASlashOrTilde_isEscaped() {
        assertThat(comparison.changes("{\"a/b~c\":1}", "{\"a/b~c\":2}")).containsExactly(
                new TermsChange("/a~1b~0c", "1", "2"));
    }
}
