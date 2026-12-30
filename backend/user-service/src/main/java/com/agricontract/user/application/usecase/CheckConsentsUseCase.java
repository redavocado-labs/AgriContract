package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentCheckQuery;
import com.agricontract.user.application.dto.ConsentStateResponse;

import java.util.List;

public interface CheckConsentsUseCase {

    /** One answer per check, in the same order. */
    List<ConsentStateResponse> execute(List<ConsentCheckQuery> checks);
}
