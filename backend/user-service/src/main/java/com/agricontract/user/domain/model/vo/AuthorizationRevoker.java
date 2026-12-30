package com.agricontract.user.domain.model.vo;

// OrganizationAuthorization.revokedBy. OPERATOR_ON_REPRESENTATIVE_REQUEST is not written: a verified representative
// request suspends the member (design §10.5) and leaves the letter as it is.
public enum AuthorizationRevoker {
    ADMINISTER, LEGAL_REPRESENTATIVE, OPERATOR_ON_REPRESENTATIVE_REQUEST
}
