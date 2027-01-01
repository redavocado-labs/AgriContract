package com.agricontract.contract.infrastructure.feign;

import com.agricontract.contract.application.dto.UserInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "user-service", url = "${user-service.url}", configuration = FeignConfig.class)
public interface UserServiceClient {

    // Service-to-service read (getInternalUserInfo): bare body, not wrapped. The public
    // /api/v1/users/{userId} carries no email and requires an end-user principal.
    @GetMapping("/internal/v1/users/{userId}")
    UserInfo getUser(@PathVariable("userId") String userId);

    /** The same read, for the phone only getCounterpartyContact may use (D186). */
    @GetMapping("/internal/v1/users/{userId}")
    UserContactInfo getContactInfo(@PathVariable("userId") String userId);

    @GetMapping("/internal/v1/organizations/members/{userId}")
    OrganizationMembershipInfo getOrganizationMembership(@PathVariable("userId") String userId);

    @GetMapping("/internal/v1/organizations/{organizationId}/party-details")
    OrganizationPartyDetails getOrganizationPartyDetails(@PathVariable("organizationId") String organizationId);
}
