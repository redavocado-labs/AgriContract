package com.agricontract.contract.application.port;

import com.agricontract.contract.application.dto.ContractReadViews.CounterpartyContact;
import com.agricontract.contract.application.exception.UserServiceUnavailableException;

/** user-service: the contact details of a party (D186). */
public interface CounterpartyContactPort {
    /**
     * Fresh read. A user or an address user-service does not have gives null fields; any other failure throws
     * {@link UserServiceUnavailableException}.
     */
    CounterpartyContact find(String userId);
}
