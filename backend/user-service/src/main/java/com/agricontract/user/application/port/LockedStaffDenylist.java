package com.agricontract.user.application.port;

/**
 * The gateway's denylist of locked staff (D162, api-gateway design 2.2). Locking ends the Keycloak sessions, but an
 * access token already issued stays valid until it expires; while the entry exists the gateway answers that token 401.
 * Best effort: neither method ever throws. When the store cannot be reached the lock or unlock still goes through and
 * DENYLIST_UNAVAILABLE is logged.
 */
public interface LockedStaffDenylist {

    // Adds the account for as long as an access token can live (accessTokenLifespan, 5 minutes).
    void add(String userId);

    // Removing an account that is not listed does nothing.
    void remove(String userId);
}
