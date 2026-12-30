package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycReadRow;
import com.agricontract.user.application.dto.PageResult;

import java.time.Instant;

public interface ListKycReadsUseCase {
    // Every filter may be null; from is inclusive, to exclusive. page is zero-based.
    PageResult<KycReadRow> execute(String actorId, Instant from, Instant to, int page, int size);
}
