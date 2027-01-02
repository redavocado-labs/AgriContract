package com.agricontract.user.domain.repository;

import java.time.LocalDate;

// Recovery codes sent per day (design §14, D183), kept apart from the codes themselves.
public interface RecoverySmsCountRepository {
    enum Scope { ACCOUNT, PHONE }

    // Adds one and returns the new total. Locks the row until the caller's transaction ends, so two requests for the
    // same subject count one after the other.
    int add(Scope scope, String subject, LocalDate day);

    // Takes one back, never below zero. Caller's transaction.
    void subtract(Scope scope, String subject, LocalDate day);

    int deleteBefore(LocalDate day);
}
