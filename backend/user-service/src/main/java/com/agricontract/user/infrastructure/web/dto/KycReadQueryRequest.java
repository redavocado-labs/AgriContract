package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.OffsetDateTime;
import java.util.UUID;

// listKycReads query parameters. from is inclusive, to exclusive.
@Data
public class KycReadQueryRequest {
    private UUID actorId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime to;

    @Min(0)
    @Max(10000)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 20;
}
