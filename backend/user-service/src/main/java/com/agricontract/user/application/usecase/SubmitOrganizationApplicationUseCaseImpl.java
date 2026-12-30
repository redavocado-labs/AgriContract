package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.BankAccountHolders;
import com.agricontract.user.application.service.LegalNames;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationDocuments;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.TradingRole;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;

/**
 * submitOrganizationApplication (design §10.6). Every valid tax code gets the same 202: an existing organization only
 * shows on the OPERATOR's review (existingOrganizationId), where the application is handled as a join. The caller's
 * realm role must equal tradingRole (403 TRADING_ROLE_MISMATCH); an account already in an organization, or with an
 * open application, gets 409 ORGANIZATION_APPLICATION_STATE_CONFLICT. One transaction under the profile row lock:
 * the application, its review and the audit row commit together, and a repeated Idempotency-Key answers the first
 * application. The bank is asked for the account holder outside that transaction, after a first check of the caller
 * that the transaction repeats under the lock: no answer means no application (503, D172), and a holder other than
 * the organization is stored for the OPERATOR to see.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmitOrganizationApplicationUseCaseImpl implements SubmitOrganizationApplicationUseCase {

    static final String OPERATION = "SUBMIT_ORGANIZATION_APPLICATION";

    private final UserProfileRepository users;
    private final KycDocumentRepository documents;
    private final OrganizationRepository organizations;
    private final OrganizationApplicationRepository applications;
    private final OrganizationReviewRepository reviews;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuditRepository audit;
    private final BankAccountHolders bankAccountHolders;
    private final LegalNames legalNames;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public OrganizationApplicationReceipt execute(SubmitOrganizationApplicationCommand c) {
        String holderName = bankAccountHolders.forCommand(c.actorId(), OPERATION, c.idempotencyKey(), fingerprint(c),
                c.bankCode(), c.bankAccountNumber(), () -> {
                    requireMayApply(users.findById(new UserId(c.actorId())).orElseThrow(() -> notFound(c)), c);
                    return legalNames.declaredBy(c.actorId()).orElse(null);
                });
        return transactions.inTransaction(() -> {
            UserProfile applicant = users.findByIdForUpdate(new UserId(c.actorId()))
                    .orElseThrow(() -> notFound(c));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    fingerprint(c));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return OrganizationApplicationReceipt.of(idempotency.resultOf(c.actorId(), OPERATION,
                        c.idempotencyKey()).orElseThrow());
            }
            requireMayApply(applicant, c);
            Instant now = OrganizationClock.now(clock);
            OrganizationApplication application = OrganizationApplication.submit(UUID.randomUUID().toString(),
                    c.actorId(), c.taxCode(), c.organizationType(), c.tradingRole(), c.applicantCapacity(),
                    c.legalRepresentativeName(), c.legalRepresentativeContact(), c.requestedPermissions(),
                    c.authorizationExpiresOn(), c.bankCode(), c.bankAccountNumber(), holderName,
                    c.confirmedTaxLookup(),
                    c.confirmedBankAccount(), c.documentIds(), now, OrganizationClock.today(clock));
            OrganizationDocuments.requireReady(documents, c.actorId(), application.getDocumentIds());
            if (application.getApplicantCapacity() == ApplicantCapacity.AUTHORIZED_PERSON
                    && !OrganizationDocuments.anyOfType(documents, c.actorId(), application.getDocumentIds(),
                    KycDocumentType.AUTHORIZATION_LETTER)) {
                throw new IllegalArgumentException("An AUTHORIZED_PERSON attaches the authorization letter: at least"
                        + " one AUTHORIZATION_LETTER document");
            }
            applications.insert(application);

            String existing = organizations.findByTaxCode(application.getTaxCode())
                    .map(Organization::getOrganizationId).orElse(null);
            OrganizationReview review = OrganizationReview.ofApplication(UUID.randomUUID().toString(), application,
                    existing, now);
            reviews.insert(review);
            audit.append(new OrganizationAuditEvent(c.actorId(), applicant.getRole().name(), "APPLICATION_SUBMITTED",
                    existing, application.getApplicationId(), review.getReviewId(), null,
                    Map.of("taxCode", application.getTaxCode(),
                            "applicantCapacity", application.getApplicantCapacity().name(),
                            "documentIds", application.getDocumentIds()), now));
            idempotency.recordResult(c.actorId(), OPERATION, c.idempotencyKey(), application.getApplicationId());
            log.info("event=organization_application_submitted applicationId={} reviewId={} applicant={}",
                    application.getApplicationId(), review.getReviewId(), c.actorId());
            return OrganizationApplicationReceipt.of(application.getApplicationId());
        });
    }

    private static NoSuchElementException notFound(SubmitOrganizationApplicationCommand c) {
        return new NoSuchElementException("User not found: " + c.actorId());
    }

    private void requireMayApply(UserProfile applicant, SubmitOrganizationApplicationCommand c) {
        // design §10.6 starts with a verified email (D45's code)
        if (!applicant.isEmailVerified()) {
            throw InvalidVerificationTransitionException.emailNotVerified("submit an organization application for");
        }
        if (TradingRole.of(applicant.getRole()).filter(role -> role == c.tradingRole()).isEmpty()) {
            throw new TradingRoleMismatchException("tradingRole must equal the caller's role "
                    + applicant.getRole());
        }
        if (memberships.findByUser(c.actorId()).isPresent()) {
            throw new OrganizationApplicationConflictException("The account already belongs to an organization");
        }
        if (applications.existsOpenByApplicant(c.actorId())) {
            throw new OrganizationApplicationConflictException("An application of this account is still open");
        }
    }

    private static String fingerprint(SubmitOrganizationApplicationCommand c) {
        return RequestFingerprint.of(Objects.toString(c.taxCode()), Objects.toString(c.organizationType()),
                Objects.toString(c.tradingRole()), Objects.toString(c.applicantCapacity()),
                Objects.toString(c.documentIds()), Boolean.toString(c.confirmedTaxLookup()),
                Objects.toString(c.legalRepresentativeName()), Objects.toString(c.legalRepresentativeContact()),
                Objects.toString(c.requestedPermissions() == null ? null
                        : c.requestedPermissions().stream().sorted().toList()),
                Objects.toString(c.authorizationExpiresOn()), Objects.toString(c.bankCode()),
                Objects.toString(c.bankAccountNumber()), Boolean.toString(c.confirmedBankAccount()));
    }
}
