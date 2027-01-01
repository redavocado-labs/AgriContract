package com.agricontract.audit.application.port;

/** DLQ replays staff proposed in this service (#258). Implemented in infrastructure. */
public interface ReplayProposals {

    /** The proposer's account was locked by this event. Runs in the caller's transaction. */
    void cancelOf(String userId, String lockEventId);
}
