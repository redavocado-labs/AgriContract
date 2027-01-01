package com.agricontract.contract.infrastructure.feign;

import com.agricontract.contract.application.dto.ContractReadViews.CounterpartyContact;
import com.agricontract.contract.application.exception.UserServiceUnavailableException;
import com.agricontract.contract.application.port.CounterpartyContactPort;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * The phone is the user's; the address is the organization's, found through the user's membership because a contract
 * stores no organization id. A 404 on any step (no such user, no organization, no address) leaves that field null.
 */
@Component
@RequiredArgsConstructor
public class CounterpartyContactAdapter implements CounterpartyContactPort {
    private final UserServiceClient users;

    @Override
    public CounterpartyContact find(String userId) {
        UserContactInfo user = orNull(userId, () -> users.getContactInfo(userId));
        OrganizationMembershipInfo membership = orNull(userId, () -> users.getOrganizationMembership(userId));
        OrganizationPartyDetails organization = membership == null || membership.organizationId() == null ? null
                : orNull(userId, () -> users.getOrganizationPartyDetails(membership.organizationId()));
        return new CounterpartyContact(user == null ? null : user.organizationName(),
                user == null ? null : user.phone(), organization == null ? null : organization.address());
    }

    private static <T> T orNull(String userId, Supplier<T> call) {
        try {
            return call.get();
        } catch (FeignException.NotFound missing) {
            return null;
        } catch (FeignException failed) {
            throw new UserServiceUnavailableException("user-service did not answer for the contact of " + userId
                    + " (HTTP " + failed.status() + ")", failed);
        }
    }
}
