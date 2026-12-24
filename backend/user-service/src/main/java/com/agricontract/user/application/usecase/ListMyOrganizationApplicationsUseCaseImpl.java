package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationApplicationStatusResponse;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// listMyOrganizationApplications: the caller's own applications, newest first; never other applicants'.
@Service
@RequiredArgsConstructor
public class ListMyOrganizationApplicationsUseCaseImpl implements ListMyOrganizationApplicationsUseCase {

    private final OrganizationApplicationRepository applications;

    @Override
    public List<OrganizationApplicationStatusResponse> execute(String userId) {
        return applications.findByApplicant(userId).stream().map(OrganizationApplicationStatusResponse::from).toList();
    }
}
