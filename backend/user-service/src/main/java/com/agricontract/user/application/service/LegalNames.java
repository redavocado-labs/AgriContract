package com.agricontract.user.application.service;

import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * The legal name of an organization that is not VERIFIED yet. It is the tax registry's name, which comes with the
 * Casso lookup (#842). Until then it is the name the applicant registered with (UserProfile.organizationName, which
 * D132 replaces): the organization is named after it, and the bank account holder is compared with it.
 */
@Component
@RequiredArgsConstructor
public class LegalNames {

    private final UserProfileRepository users;

    public Optional<String> declaredBy(String applicantUserId) {
        return users.findById(new UserId(applicantUserId))
                .map(UserProfile::getOrganizationName)
                .filter(name -> !name.isBlank());
    }
}
