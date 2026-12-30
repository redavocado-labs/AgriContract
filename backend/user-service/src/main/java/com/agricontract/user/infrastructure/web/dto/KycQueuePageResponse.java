package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.application.dto.KycQueueItemResponse;
import com.agricontract.user.application.dto.KycQueueResult;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.vo.VerificationStatus;

import java.util.List;
import java.util.Map;

// Contract KycQueuePage: exactly these fields.
public record KycQueuePageResponse(List<KycQueueItemResponse> content, int page, int size, long totalElements,
                                   int totalPages, Map<VerificationStatus, Long> statusCounts) {

    public static KycQueuePageResponse from(KycQueueResult result) {
        PageResult<KycQueueItemResponse> rows = result.rows();
        return new KycQueuePageResponse(rows.content(), rows.page(), rows.size(), rows.totalElements(),
                (int) Math.ceil((double) rows.totalElements() / rows.size()), result.statusCounts());
    }
}
