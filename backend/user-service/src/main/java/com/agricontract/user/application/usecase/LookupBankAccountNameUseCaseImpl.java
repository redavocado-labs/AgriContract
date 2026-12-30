package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.BankAccountNameLookupResult;
import com.agricontract.user.application.exception.BankAccountNotFoundException;
import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.service.LegalNames;
import com.agricontract.user.domain.model.AccountHolder;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * lookupBankAccountName (design §10.6c, D142): nothing is stored. The holder is compared with the caller's own
 * organization when the tax code is its tax code, else with the name the caller applies under. Another organization's
 * tax code is never looked up here: the answer would tell that it is on the platform (§10.6).
 */
@Service
@RequiredArgsConstructor
public class LookupBankAccountNameUseCaseImpl implements LookupBankAccountNameUseCase {

    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final LegalNames legalNames;
    private final BankAccountNames bankAccountNames;

    @Override
    public BankAccountNameLookupResult execute(String userId, String taxCode, String bankCode,
                                               String accountNumber) {
        Optional<Organization> own = memberships.findByUser(userId).map(OrganizationMembership::getOrganizationId)
                .flatMap(organizations::findById).filter(o -> o.getTaxCode().equals(taxCode));
        String legalName = own.map(Organization::getLegalName)
                .orElseGet(() -> legalNames.declaredBy(userId).orElse(null));
        String holder = bankAccountNames.holderOf(bankCode, accountNumber, legalName)
                .orElseThrow(BankAccountNotFoundException::new);
        return new BankAccountNameLookupResult(bankCode, Organization.mask(accountNumber), holder,
                AccountHolder.matches(holder, own.map(Organization::getType).orElse(null), legalName,
                        own.map(Organization::getLegalRepresentativeName).orElse(null)));
    }
}
