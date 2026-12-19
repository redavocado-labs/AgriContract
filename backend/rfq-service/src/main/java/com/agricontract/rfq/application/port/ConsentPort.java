package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.ConsentCheck;
import java.util.List;

/**
 * user-service checkConsentInternal, asked right before acting. One answer per check, same order. Fail-closed:
 * any failure to answer is "not granted" for every check, never an exception.
 */
public interface ConsentPort {
    List<Boolean> granted(List<ConsentCheck> checks);
}
