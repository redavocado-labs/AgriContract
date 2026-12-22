package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PublicOrganizationResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// getPublicOrganization: the counterparty page (D132). Name, type, trading role, verified and since when only.
@Service
@RequiredArgsConstructor
public class GetPublicOrganizationUseCaseImpl implements GetPublicOrganizationUseCase {

    private final OrganizationRepository organizations;

    @Override
    public PublicOrganizationResponse execute(String organizationId) {
        Organization o = organizations.findById(organizationId)
                .orElseThrow(() -> OrganizationNotFoundException.organization(organizationId));
        return new PublicOrganizationResponse(o.getOrganizationId(), o.getLegalName(), o.getType().name(),
                o.getTradingRole().name(), null, o.isVerified(),
                o.isVerified() && o.getVerifiedAt() != null
                        ? o.getVerifiedAt().atZone(OrganizationClock.ZONE).toLocalDate() : null);
    }
}
