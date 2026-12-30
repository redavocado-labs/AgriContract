package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.VerificationStatus;

import java.util.Map;

// One page of the KYC queue, and how many profiles match the same q and role in each status.
public record KycQueueResult(PageResult<KycQueueItemResponse> rows, Map<VerificationStatus, Long> statusCounts) {
}
