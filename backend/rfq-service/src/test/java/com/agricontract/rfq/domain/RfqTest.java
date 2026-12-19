package com.agricontract.rfq.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.rfq.domain.model.CloseReason;
import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqRuleViolation;
import com.agricontract.rfq.domain.model.RfqStatus;
import com.agricontract.rfq.domain.model.RfqTerms;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RfqTest {

    private static final Instant NOW = Instant.parse("2026-12-19T08:00:00Z");

    private static Rfq draft() {
        return Rfq.draft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Fixtures.terms(), null, null, NOW);
    }

    private static String code(Runnable action) {
        try {
            action.run();
        } catch (RfqRuleViolation e) {
            return e.code();
        }
        throw new AssertionError("expected a rule violation");
    }

    @Test
    void publishDefaultsTheExpiryTo14Days() {
        Rfq rfq = draft();
        rfq.publish(NOW);
        assertThat(rfq.status()).isEqualTo(RfqStatus.OPEN);
        assertThat(rfq.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(14)));
        assertThat(rfq.version()).isEqualTo(1);
    }

    @Test
    void publishRefusesAnExpiryBeyond30Days() {
        Rfq rfq = Rfq.draft(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Fixtures.terms(),
                NOW.plus(Duration.ofDays(31)), null, NOW);
        assertThat(code(() -> rfq.publish(NOW))).isEqualTo("RFQ_EXPIRY_TOO_LATE");
    }

    @Test
    void draftEditKeepsVersionOneAndOpenEditCreatesANewVersion() {
        Rfq rfq = draft();
        assertThat(rfq.edit(Fixtures.terms(List.of("66")), null, NOW)).isFalse();
        assertThat(rfq.version()).isEqualTo(1);
        rfq.publish(NOW);
        assertThat(rfq.edit(Fixtures.terms(List.of("67")), null, NOW.plusSeconds(60))).isTrue();
        assertThat(rfq.version()).isEqualTo(2);
        assertThat(rfq.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(14)));
    }

    @Test
    void openEditMayExtendTheExpiryOnlyWithin30DaysOfPublishing() {
        Rfq rfq = draft();
        rfq.publish(NOW);
        rfq.edit(Fixtures.terms(), NOW.plus(Duration.ofDays(30)), NOW.plus(Duration.ofDays(10)));
        assertThat(rfq.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
        assertThat(code(() -> rfq.edit(Fixtures.terms(), NOW.plus(Duration.ofDays(30)).plusSeconds(1),
                NOW.plus(Duration.ofDays(11))))).isEqualTo("RFQ_EXPIRY_TOO_LATE");
    }

    @Test
    void coffeeTypeCannotChange() {
        Rfq rfq = draft();
        RfqTerms arabica = new RfqTerms(CoffeeType.ARABICA, new BigDecimal("12.5"), new BigDecimal("1"),
                new BigDecimal("5"), new BigDecimal("10000"), new BigDecimal("50000.00"), List.of(),
                Fixtures.NEED_BY, false, null);
        assertThat(code(() -> rfq.edit(arabica, null, NOW))).isEqualTo("RFQ_COFFEE_TYPE_IMMUTABLE");
    }

    @Test
    void closedNeverReopensAndCannotBeEditedOrDeleted() {
        Rfq rfq = draft();
        rfq.requireDraft();
        rfq.publish(NOW);
        rfq.close(NOW.plusSeconds(1));
        assertThat(rfq.closeReason()).isEqualTo(CloseReason.BUYER_CLOSED);
        assertThat(code(() -> rfq.close(NOW))).isEqualTo("RFQ_NOT_OPEN");
        assertThat(code(() -> rfq.publish(NOW))).isEqualTo("RFQ_NOT_DRAFT");
        assertThat(code(() -> rfq.edit(Fixtures.terms(), null, NOW))).isEqualTo("RFQ_CLOSED");
        assertThat(code(rfq::requireDraft)).isEqualTo("RFQ_NOT_DRAFT");
    }

    @Test
    void expiryClosesAsExpiredOnlyWhenDue() {
        Rfq rfq = draft();
        rfq.publish(NOW);
        assertThat(rfq.expireIfDue(NOW.plus(Duration.ofDays(13)))).isFalse();
        assertThat(rfq.expireIfDue(NOW.plus(Duration.ofDays(14)))).isTrue();
        assertThat(rfq.closeReason()).isEqualTo(CloseReason.EXPIRED);
    }

    @Test
    void termsRejectOutOfRangeValues() {
        assertThatThrownBy(() -> new RfqTerms(CoffeeType.ROBUSTA, new BigDecimal("0"), BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.TEN, new BigDecimal("1.00"), List.of(), Fixtures.NEED_BY, false, null))
                .isInstanceOf(RfqRuleViolation.class);
        assertThatThrownBy(() -> new RfqTerms(CoffeeType.ROBUSTA, new BigDecimal("12.555"), BigDecimal.ONE,
                BigDecimal.ONE, BigDecimal.TEN, new BigDecimal("1.00"), List.of(), Fixtures.NEED_BY, false, null))
                .isInstanceOf(RfqRuleViolation.class);
        assertThatThrownBy(() -> new RfqTerms(CoffeeType.ROBUSTA, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.TEN, new BigDecimal("1.00"), List.of("66", "66"), Fixtures.NEED_BY, false, null))
                .isInstanceOf(RfqRuleViolation.class);
    }
}
