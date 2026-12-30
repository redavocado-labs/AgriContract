package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.Organization;

import java.time.Instant;

public interface OrganizationBankAccountPublisher {
    // user.organization_bank_account_set, in the caller's transaction. The organization must have a holder name.
    void bankAccountSet(Organization organization, Instant setAt);
}
