package com.agricontract.user.application.service;

import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.IdentityAccounts.EmailHolder;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Whether the new email and phone of a papers recovery belong to another account than the one being recovered (design
 * §14, D187). A login that registered itself with the email and never verified it does not count: the 24-hour purge
 * deletes it. Every other login Keycloak has with the email (staff, seed, verified) does.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RecoveryContactOwners {

    private final UserProfileRepository users;
    private final IdentityAccounts identityAccounts;

    /**
     * For the form and the first approval. accountId is any unused id when no account matched: every owner is then
     * another account. Keycloak being down does not refuse here; the end of the recovery asks it again.
     */
    public void requireFree(String newEmail, String newPhone, String accountId) {
        requireNotVerifiedByAnother(newEmail, newPhone, accountId);
        try {
            if (isOnAPermanentLogin(newEmail, accountId)) {
                throw new EmailAlreadyClaimedException();
            }
        } catch (IdentityProviderUnavailableException e) {
            log.warn("event=recovery_email_not_checked_in_keycloak accountId={}", accountId);
        }
    }

    public void requireNotVerifiedByAnother(String newEmail, String newPhone, String accountId) {
        if (users.isEmailVerifiedByAnotherUser(newEmail, new UserId(accountId))) {
            throw new EmailAlreadyClaimedException();
        }
        if (users.isPhoneVerifiedByAnotherUser(newPhone, new UserId(accountId))) {
            throw new PhoneAlreadyClaimedException();
        }
    }

    public boolean isOnAPermanentLogin(String newEmail, String accountId) {
        return identityAccounts.otherHolderOf(newEmail, accountId) == EmailHolder.PERMANENT;
    }
}
