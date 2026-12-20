package com.agricontract.product.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.product.application.dto.BusinessDay;
import com.agricontract.product.application.dto.PlatformStats;
import com.agricontract.product.application.dto.ProvinceRow;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.repository.MarketplaceStatsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class ReferenceDataUseCaseImpl implements ReferenceDataUseCase {

    private final VietnamBusinessDays businessDays;
    private final MarketplaceStatsRepository statsRepository;
    private final Clock clock;

    @Override
    public List<ProvinceRow> provinces() {
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi"));
        return Arrays.stream(Province.values()).map(ProvinceRow::of)
                .sorted(Comparator.comparing(ProvinceRow::name, vietnamese))
                .toList();
    }

    @Override
    public List<BusinessDay> businessDays(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("to must not be before from");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_BUSINESS_DAY_SPAN) {
            throw new IllegalArgumentException("to must be at most " + MAX_BUSINESS_DAY_SPAN + " days after from");
        }
        return from.datesUntil(to.plusDays(1))
                .map(date -> new BusinessDay(date, businessDays.isBusinessDay(date)))
                .toList();
    }

    @Override
    public PlatformStats platformStats() {
        MarketplaceStatsRepository.Counts counts = statsRepository.counts();
        return new PlatformStats(counts.availableListings(), counts.sellersWithListings(), counts.provinces(),
                clock.instant());
    }
}
