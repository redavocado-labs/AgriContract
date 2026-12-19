package com.agricontract.rfq.domain.matching;

import java.math.BigDecimal;
import java.util.Objects;

/** The three CoffeeQualitySpec values a listing declares (seller-declared, design §8). */
public record QualitySpec(BigDecimal moisturePercent, BigDecimal foreignMatterPercent,
                          BigDecimal blackBrokenBeansPercent) {
    public QualitySpec {
        Objects.requireNonNull(moisturePercent, "moisturePercent");
        Objects.requireNonNull(foreignMatterPercent, "foreignMatterPercent");
        Objects.requireNonNull(blackBrokenBeansPercent, "blackBrokenBeansPercent");
    }
}
