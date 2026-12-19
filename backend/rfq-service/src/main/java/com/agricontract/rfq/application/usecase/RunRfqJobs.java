package com.agricontract.rfq.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** What the scheduled jobs call: expire due RFQs, then retry matches that failed. */
@Service
@RequiredArgsConstructor
public class RunRfqJobs {

    private final ManageRfqs manage;
    private final MatchRfq matcher;

    public int expireDue(int limit) {
        return manage.expireDue(limit);
    }

    public void rematchStale(int limit) {
        matcher.rematchStale(limit);
    }
}
