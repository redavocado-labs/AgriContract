package com.agricontract.user.application.service;

import com.agricontract.user.domain.repository.RecoverySmsCountRepository;
import com.agricontract.user.domain.repository.RecoverySmsCountRepository.Scope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;

/**
 * At most 5 recovery codes by SMS per Vietnam calendar day (design §14, D183), per account or per new phone number. The
 * count is stored apart from the codes, so replacing, using or expiring a code does not give one back. A code whose SMS
 * failed counts too: after a timeout nobody knows whether it was delivered. Only a code whose SMS was never attempted
 * is given back.
 */
@Component
@RequiredArgsConstructor
public class RecoverySmsLimit {

    public static final int CODES_PER_DAY = 5;

    private final RecoverySmsCountRepository counts;

    /** Counts one code in the caller's transaction; false when the day's codes are used up. */
    public boolean take(Scope scope, String subject, Instant now) {
        return counts.add(scope, subject, LocalDate.ofInstant(now, OrganizationClock.ZONE)) <= CODES_PER_DAY;
    }

    /** Takes back one code counted at countedAt: no SMS was attempted. Caller's transaction. */
    public void giveBack(Scope scope, String subject, Instant countedAt) {
        counts.subtract(scope, subject, LocalDate.ofInstant(countedAt, OrganizationClock.ZONE));
    }
}
