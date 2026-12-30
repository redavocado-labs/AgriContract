package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.vo.ConsentScopeType;

/** Asks the owning service which organization an RFQ, listing or contract belongs to (design §12, #851). */
public interface ConsentScopeOwners {

    /**
     * @return the organization that may give this consent
     * @throws com.agricontract.user.domain.exception.ConsentNotFoundException no such RFQ, listing or contract
     * @throws com.agricontract.user.application.exception.DependencyUnavailableException the service did not answer
     */
    String ownerOrganizationId(ConsentScopeType scopeType, String scopeId);
}
