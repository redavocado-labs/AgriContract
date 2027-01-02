package com.agricontract.user.application.port;

import java.time.Instant;
import java.util.List;

/**
 * The login accounts, kept in Keycloak (D59). user-service's own record of a verified email is the source of truth;
 * Keycloak's emailVerified flag is a copy. Every method throws IdentityProviderUnavailableException when Keycloak
 * cannot be reached or refuses the call.
 */
public interface IdentityAccounts {

    // Self-registered accounts (realm role BUYER or SELLER) that Keycloak still marks unverified and that were created
    // before cutoff. Staff accounts and accounts without a creation time (imported seed) are never returned.
    List<String> unverifiedSelfRegisteredCreatedBefore(Instant cutoff);

    void markEmailVerified(String userId);

    // Account recovery (design §14, D183): removes the password, ends every session, then moves the login to this
    // address, already proven; the owner sets a new password with forgot-password. The id stays. Safe to repeat after a
    // failure. An email Keycloak has on another account: IdentityAccountExistsException, and nothing was changed.
    void moveLogin(String userId, String newEmail);

    // Who has this email in Keycloak, other than userId. UNVERIFIED_SELF_REGISTERED: a login the D59 purge deletes unless
    // its email is verified first. PERMANENT: any login the purge never deletes (staff, seed, verified).
    enum EmailHolder { NONE, UNVERIFIED_SELF_REGISTERED, PERMANENT }

    EmailHolder otherHolderOf(String email, String userId);

    // Deleting an account that no longer exists does nothing.
    void delete(String userId);

    // Staff accounts (design §13, D141). Creates an enabled login with emailVerified, the email as username, the
    // display name as first name and exactly one realm role, with no password: the person sets it through the mail of
    // sendSetPasswordEmail. Returns the Keycloak id. An email Keycloak already has: IdentityAccountExistsException.
    String createStaffAccount(String email, String displayName, String realmRole);

    // Keycloak's UPDATE_PASSWORD action mail, so no ADMIN ever holds the password.
    void sendSetPasswordEmail(String userId);

    // Disables the login and ends every live session of the account (a refresh then fails).
    void disableAndLogout(String userId);

    void enable(String userId);
}
