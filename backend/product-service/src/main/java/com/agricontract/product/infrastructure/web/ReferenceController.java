package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.BusinessDay;
import com.agricontract.product.application.dto.PlatformStats;
import com.agricontract.product.application.dto.ProvinceRow;
import com.agricontract.product.application.usecase.ReferenceDataUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

// Public reference reads (#901): no sign-in, the same answer for everyone.
@RestController
@RequiredArgsConstructor
public class ReferenceController {

    private final ReferenceDataUseCase referenceData;

    @GetMapping("/api/v1/reference/provinces")
    public ResponseEntity<List<ProvinceRow>> listProvinces() {
        return ResponseEntity.ok(referenceData.provinces());
    }

    @GetMapping("/api/v1/reference/business-days")
    public ResponseEntity<List<BusinessDay>> listBusinessDays(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(referenceData.businessDays(from, to));
    }

    @GetMapping("/api/v1/public/stats")
    public ResponseEntity<PlatformStats> getPlatformStats() {
        return ResponseEntity.ok(referenceData.platformStats());
    }
}
