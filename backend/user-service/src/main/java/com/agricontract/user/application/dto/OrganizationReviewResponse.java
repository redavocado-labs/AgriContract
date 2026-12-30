package com.agricontract.user.application.dto;

import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.RepresentativeChange;
import com.agricontract.user.domain.model.RepresentativeRequest;
import com.agricontract.user.domain.model.ReviewProposal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * OrganizationReview. taxVerification stays null until the Casso lookup (#842); the bank holder name and its match are
 * null for an application submitted before the bank lookup (#884).
 */
public record OrganizationReviewResponse(String reviewId, String kind, String stage, String taxCode,
                                         String organizationName, String applicantDisplayName,
                                         Submission submission, String existingOrganizationId,
                                         String applicantUserId, List<String> documentIds, Object taxVerification,
                                         List<String> anomalySignals, String makerOperatorId,
                                         ReviewProposal proposal, String checkerOperatorId, Instant createdAt,
                                         Instant decidedAt) {

    /** requestType and memberName (as typed in the form) are filled for a REPRESENTATIVE_REQUEST only. */
    public record Submission(String organizationType, String tradingRole, String applicantCapacity,
                             String legalRepresentativeName, String legalRepresentativeContact,
                             List<String> requestedPermissions, LocalDate authorizationExpiresOn,
                             String memberUserId, String requestType, String memberName, String letterNumber,
                             String newRepresentativeName,
                             String maskedBankAccount, String bankCode, String accountHolderName,
                             Boolean accountHolderMatchesLegalName) {
        public static Submission of(RepresentativeRequest r) {
            return new Submission(null, null, null, r.representativeName(), r.contact(), List.of(), null,
                    r.memberUserId(), r.type().name(), r.memberName(), null, null, null, null, null, null);
        }

        public static Submission of(RepresentativeChange c) {
            return new Submission(null, null, null, null, c.newRepresentativeContact(), List.of(), null,
                    c.newRepresentativeUserId(), null, null, null, c.newRepresentativeName(), null, null, null, null);
        }

        public static Submission of(OrganizationAuthorization a) {
            return new Submission(null, null, null, null, null,
                    a.getPermissions().stream().sorted().map(Enum::name).toList(),
                    LocalDate.ofInstant(a.getExpiresAt(), OrganizationClock.ZONE), a.getMemberUserId(), null, null,
                    a.getLetterNumber(), null, null, null, null, null);
        }

        public static Submission of(OrganizationProfileChange c, Boolean holderMatchesLegalName) {
            return new Submission(null, null, null, null, null, List.of(), null, null, null, null, null, null,
                    c.maskedBankAccount(), c.bankCode(), c.bankAccountHolderName(), holderMatchesLegalName);
        }

        public static Submission of(OrganizationApplication a, Boolean holderMatchesLegalName) {
            return new Submission(a.getOrganizationType().name(), a.getTradingRole().name(),
                    a.getApplicantCapacity().name(), a.getLegalRepresentativeName(),
                    a.getLegalRepresentativeContact(),
                    a.getRequestedPermissions().stream().sorted().map(Enum::name).toList(),
                    a.getAuthorizationExpiresOn(), null, null, null, null, null, a.maskedBankAccount(),
                    a.getBankCode(), a.getBankAccountHolderName(), holderMatchesLegalName);
        }
    }

    public static OrganizationReviewResponse of(OrganizationReview r, Submission submission, List<String> documentIds,
                                                String existingOrganizationId, String organizationName,
                                                String applicantDisplayName, List<String> anomalySignals) {
        return new OrganizationReviewResponse(r.getReviewId(), r.getKind().name(), r.getStage().name(),
                r.getTaxCode(), organizationName, applicantDisplayName, submission, existingOrganizationId,
                r.getApplicantUserId(), documentIds, null, anomalySignals, r.getMakerOperatorId(), r.getProposal(),
                r.getCheckerOperatorId(), r.getCreatedAt(), r.getDecidedAt());
    }
}
