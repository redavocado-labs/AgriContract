package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.OrganizationApplication;

import java.time.Instant;
import java.util.List;

// OrganizationApplicationStatus. legalName stays null until the tax lookup (#842) gives one.
public record OrganizationApplicationStatusResponse(String applicationId, String taxCode, String legalName,
                                                    String status, List<String> requestedDocuments,
                                                    String rejectionReason, Instant submittedAt,
                                                    Instant decidedAt) {
    public static OrganizationApplicationStatusResponse from(OrganizationApplication a) {
        return new OrganizationApplicationStatusResponse(a.getApplicationId(), a.getTaxCode(), null,
                a.getStatus().name(), a.getRequestedDocuments(), a.getRejectionReason(), a.getSubmittedAt(),
                a.getDecidedAt());
    }
}
