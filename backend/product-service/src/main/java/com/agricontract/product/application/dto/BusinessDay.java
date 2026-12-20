package com.agricontract.product.application.dto;

import java.time.LocalDate;

/** listBusinessDays row (#901). */
public record BusinessDay(LocalDate date, boolean businessDay) {
}
