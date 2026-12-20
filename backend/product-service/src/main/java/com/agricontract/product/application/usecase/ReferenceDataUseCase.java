package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.BusinessDay;
import com.agricontract.product.application.dto.PlatformStats;
import com.agricontract.product.application.dto.ProvinceRow;

import java.time.LocalDate;
import java.util.List;

/** Public reference reads (#901): listProvinces, listBusinessDays, getPlatformStats. */
public interface ReferenceDataUseCase {

    int MAX_BUSINESS_DAY_SPAN = 366;

    List<ProvinceRow> provinces();

    /** Each date from {@code from} to {@code to}, both included; at most 366 days after from, else 400. */
    List<BusinessDay> businessDays(LocalDate from, LocalDate to);

    PlatformStats platformStats();
}
