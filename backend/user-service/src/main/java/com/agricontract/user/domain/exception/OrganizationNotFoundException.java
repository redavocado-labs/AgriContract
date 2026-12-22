package com.agricontract.user.domain.exception;

import lombok.Getter;

// 404 for an organization, application or review the caller may not see; another applicant's application is absent,
// never "forbidden".
@Getter
public class OrganizationNotFoundException extends RuntimeException {
    private final String code;

    public OrganizationNotFoundException(String code, String message) {
        super(message);
        this.code = code;
    }

    public static OrganizationNotFoundException organization(String id) {
        return new OrganizationNotFoundException("ORGANIZATION_NOT_FOUND", "Organization not found: " + id);
    }

    public static OrganizationNotFoundException application(String id) {
        return new OrganizationNotFoundException("ORGANIZATION_APPLICATION_NOT_FOUND",
                "Organization application not found: " + id);
    }

    public static OrganizationNotFoundException review(String id) {
        return new OrganizationNotFoundException("ORGANIZATION_REVIEW_NOT_FOUND",
                "Organization review not found: " + id);
    }
}
