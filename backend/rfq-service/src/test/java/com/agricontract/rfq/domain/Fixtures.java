package com.agricontract.rfq.domain;

import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.QualitySpec;
import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.model.RfqTerms;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** An RFQ for 10 t of Robusta, max 12.5 / 1.0 / 5.0 %, ceiling 50 000 VND/kg, needed by 2027-01-31, any province. */
public final class Fixtures {

    public static final LocalDate NEED_BY = LocalDate.of(2027, 1, 31);

    private Fixtures() {
    }

    public static RfqTerms terms() {
        return terms(List.of());
    }

    public static RfqTerms terms(List<String> provinces) {
        return new RfqTerms(CoffeeType.ROBUSTA, new BigDecimal("12.50"), new BigDecimal("1.00"),
                new BigDecimal("5.00"), new BigDecimal("10000"), new BigDecimal("50000.00"), provinces, NEED_BY,
                false, null);
    }

    /** A perfect listing: within every limit, at the ceiling, available on time, 10 t, province 66. */
    public static ListingCandidate perfect() {
        return listing(UUID.randomUUID(), UUID.randomUUID(), new QualitySpec(new BigDecimal("12.50"),
                new BigDecimal("1.00"), new BigDecimal("5.00")), "50000.00", "10000", NEED_BY);
    }

    public static ListingCandidate listing(UUID listingId, UUID seller, QualitySpec spec, String price,
                                           String available, LocalDate availableOn) {
        return new ListingCandidate(listingId, "v1", seller, spec, new BigDecimal(price), new BigDecimal(available),
                new BigDecimal("500"), availableOn, List.of("66"), "PASS", "Robusta Đắk Lắk", null);
    }
}
