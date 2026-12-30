package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentRecordResponse;
import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.vo.ConsentCode;

import java.util.List;

public interface ListMyConsentsUseCase {

    /** The state now of every consent the caller or their organization ever changed. code and scopeId may be null. */
    List<ConsentStateResponse> current(String userId, ConsentCode code, String scopeId);

    PageResult<ConsentRecordResponse> history(String userId, ConsentCode code, String scopeId, int page, int size);
}
