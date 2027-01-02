package com.agricontract.user.domain.model.vo;

// Why the system, not an OPERATOR, rejected a papers request (design §14): the owner recovered by phone (D181), or
// another account took the new email or phone during the wait (D183).
public enum SystemCloseReason {
    RECOVERED_BY_PHONE,
    CONTACT_TAKEN
}
