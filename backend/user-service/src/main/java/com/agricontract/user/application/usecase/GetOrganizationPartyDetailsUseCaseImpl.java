package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PartyDetailsResponse;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * getOrganizationPartyDetailsInternal (D143): read on every create or change of contract terms, so never cached. A
 * contract may not print an empty address, so an organization without one is a 404 with its own code: the caller
 * stops, and the code says why.
 */
@Service
@RequiredArgsConstructor
public class GetOrganizationPartyDetailsUseCaseImpl implements GetOrganizationPartyDetailsUseCase {

    private final OrganizationRepository organizations;

    @Override
    public PartyDetailsResponse execute(String organizationId) {
        Organization organization = organizations.findById(organizationId)
                .orElseThrow(() -> OrganizationNotFoundException.organization(organizationId));
        if (organization.getAddress() == null || organization.getAddress().isBlank()) {
            throw OrganizationNotFoundException.address(organizationId);
        }
        return new PartyDetailsResponse(organization.getOrganizationId(), organization.getType().name(),
                organization.getLegalName(), organization.getTaxCode(), organization.getAddress());
    }
}
