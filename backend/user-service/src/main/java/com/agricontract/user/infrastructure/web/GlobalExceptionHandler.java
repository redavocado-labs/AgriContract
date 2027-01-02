package com.agricontract.user.infrastructure.web;

import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.common.exception.UserAlreadyExistsException;
import com.agricontract.user.application.exception.BankAccountNotFoundException;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.exception.VerificationEmailNotSentException;
import com.agricontract.user.application.exception.VerificationSmsNotSentException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneNotVerifiedException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.exception.ConcurrentProfileUpdateException;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.exception.RecoveryContactsNotVerifiedException;
import com.agricontract.user.domain.exception.ConsentConflictException;
import com.agricontract.user.domain.exception.ConsentNotFoundException;
import com.agricontract.user.domain.exception.ConsentScopeNotOwnedException;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.EmailVerificationConflictException;
import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.exception.LastAdminProtectedException;
import com.agricontract.user.domain.exception.NotAnInspectorException;
import com.agricontract.user.domain.exception.ReadAuditUnavailableException;
import com.agricontract.user.domain.exception.SelfKycDecisionException;
import com.agricontract.user.domain.exception.SelfStaffLockException;
import com.agricontract.user.domain.exception.StaffAccountLockedException;
import com.agricontract.user.domain.exception.StaffRoleNotAvailableException;
import com.agricontract.user.domain.exception.DuplicateOrganizationException;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.NoSuchElementException;

// Validation, malformed requests, access denied and the generic 500 come from the shared handler. Domain exceptions
// stay free of web types, so their status and code are mapped here. 409 codes follow the error-catalog families.
@RestControllerAdvice
public class GlobalExceptionHandler extends ErrorEnvelopeExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ErrorEnvelope> handleNotFound(NoSuchElementException ex, HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", ex.getMessage(), request);
    }

    // Email verification 409s are all *_STATE_CONFLICT: the caller refreshes, then asks for a new code or stops.
    @ExceptionHandler(EmailAlreadyClaimedException.class)
    public ResponseEntity<ErrorEnvelope> handleEmailAlreadyClaimed(EmailAlreadyClaimedException ex,
                                                                   HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, EmailAlreadyClaimedException.REASON, ex.getMessage(), request);
    }

    @ExceptionHandler(EmailVerificationConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleEmailVerificationConflict(EmailVerificationConflictException ex,
                                                                         HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    // Phone verification (D141): PHONE_ALREADY_CLAIMED, PHONE_ALREADY_VERIFIED and the code-state reasons.
    @ExceptionHandler(PhoneAlreadyClaimedException.class)
    public ResponseEntity<ErrorEnvelope> handlePhoneAlreadyClaimed(PhoneAlreadyClaimedException ex,
                                                                   HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, PhoneAlreadyClaimedException.REASON, ex.getMessage(), request);
    }

    @ExceptionHandler(PhoneVerificationConflictException.class)
    public ResponseEntity<ErrorEnvelope> handlePhoneVerificationConflict(PhoneVerificationConflictException ex,
                                                                         HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    @ExceptionHandler(PhoneNotVerifiedException.class)
    public ResponseEntity<ErrorEnvelope> handlePhoneNotVerified(PhoneNotVerifiedException ex,
                                                                HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, PhoneNotVerifiedException.REASON, ex.getMessage(), request);
    }

    // Account recovery (#876, design §14)
    @ExceptionHandler(RecoveryCodeRejectedException.class)
    public ResponseEntity<ErrorEnvelope> handleRecoveryCodeRejected(RecoveryCodeRejectedException ex,
                                                                    HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, RecoveryCodeRejectedException.REASON, ex.getMessage(), request);
    }

    @ExceptionHandler(RecoveryContactsNotVerifiedException.class)
    public ResponseEntity<ErrorEnvelope> handleRecoveryContactsNotVerified(RecoveryContactsNotVerifiedException ex,
                                                                           HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, RecoveryContactsNotVerifiedException.REASON, ex.getMessage(), request);
    }

    @ExceptionHandler(AccountRecoveryNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> handleAccountRecoveryNotFound(AccountRecoveryNotFoundException ex,
                                                                       HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, AccountRecoveryNotFoundException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(AccountRecoveryConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleAccountRecoveryConflict(AccountRecoveryConflictException ex,
                                                                       HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    @ExceptionHandler(VerificationSmsNotSentException.class)
    public ResponseEntity<ErrorEnvelope> handleVerificationSmsNotSent(VerificationSmsNotSentException ex,
                                                                      HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "VERIFICATION_SMS_NOT_SENT",
                "Verification SMS could not be sent; try again", request);
    }

    @ExceptionHandler(InvalidVerificationCodeException.class)
    public ResponseEntity<ErrorEnvelope> handleInvalidVerificationCode(InvalidVerificationCodeException ex,
                                                                       HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, InvalidVerificationCodeException.REASON, ex.getMessage(), request);
    }

    @ExceptionHandler(VerificationEmailNotSentException.class)
    public ResponseEntity<ErrorEnvelope> handleVerificationEmailNotSent(VerificationEmailNotSentException ex,
                                                                        HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "VERIFICATION_EMAIL_NOT_SENT",
                "Verification email could not be sent; try again", request);
    }

    @ExceptionHandler(UserAlreadyExistsException.class)
    public ResponseEntity<ErrorEnvelope> handleUserAlreadyExists(UserAlreadyExistsException ex,
                                                                 HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, "USER_ALREADY_EXISTS", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidVerificationTransitionException.class)
    public ResponseEntity<ErrorEnvelope> handleInvalidTransition(InvalidVerificationTransitionException ex,
                                                                 HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, "VERIFICATION_STATE_CONFLICT", ex.getMessage(), request);
    }

    // Optimistic lock lost: the caller reloads the profile and retries.
    @ExceptionHandler(ConcurrentProfileUpdateException.class)
    public ResponseEntity<ErrorEnvelope> handleConcurrentUpdate(ConcurrentProfileUpdateException ex,
                                                                HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, "USER_PROFILE_VERSION_MISMATCH", ex.getMessage(), request);
    }

    @ExceptionHandler(SelfKycDecisionException.class)
    public ResponseEntity<ErrorEnvelope> handleSelfKycDecision(SelfKycDecisionException ex,
                                                               HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, "SELF_KYC_DECISION", ex.getMessage(), request);
    }

    // Fail-closed: the audit store is a dependency of the read, so its failure is unavailability, not a client error.
    @ExceptionHandler(ReadAuditUnavailableException.class)
    public ResponseEntity<ErrorEnvelope> handleReadAuditUnavailable(ReadAuditUnavailableException ex,
                                                                    HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "READ_AUDIT_UNAVAILABLE",
                "Service temporarily unavailable", request);
    }

    // KYC documents (#748): PROFILE_VERIFIED, KYC_DOCUMENT_LIMIT_REACHED, KYC_DOCUMENTS_MISSING, FILE_NOT_READY,
    // FILE_REJECTED, LEGAL_HOLD_ACTIVE.
    @ExceptionHandler(KycDocumentConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleKycDocumentConflict(KycDocumentConflictException ex,
                                                                   HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    @ExceptionHandler(KycDocumentNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> handleKycDocumentNotFound(KycDocumentNotFoundException ex,
                                                                   HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, "KYC_DOCUMENT_NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(KycFileInvalidException.class)
    public ResponseEntity<ErrorEnvelope> handleKycFileInvalid(KycFileInvalidException ex, HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", ex.getMessage(), request);
    }

    @ExceptionHandler(KycFileTooLargeException.class)
    public ResponseEntity<ErrorEnvelope> handleKycFileTooLarge(KycFileTooLargeException ex,
                                                               HttpServletRequest request) {
        return envelope(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", ex.getMessage(), request);
    }

    // Nothing was recorded, or the read can be repeated: safe to retry with the same key.
    @ExceptionHandler(FileServiceUnavailableException.class)
    public ResponseEntity<ErrorEnvelope> handleFileServiceUnavailable(FileServiceUnavailableException ex,
                                                                      HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "FILE_SERVICE_UNAVAILABLE",
                "The file store is unavailable; try again", request);
    }

    // Staff accounts (design §13) and account recoveries (§14).
    // An email Keycloak already has is the same conflict as one a profile already has.
    @ExceptionHandler(IdentityAccountExistsException.class)
    public ResponseEntity<ErrorEnvelope> handleIdentityAccountExists(IdentityAccountExistsException ex,
                                                                     HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, EmailAlreadyClaimedException.REASON, ex.getMessage(), request);
    }

    @ExceptionHandler(IdempotencyKeyReusedException.class)
    public ResponseEntity<ErrorEnvelope> handleIdempotencyKeyReused(IdempotencyKeyReusedException ex,
                                                                    HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", ex.getMessage(), request);
    }

    @ExceptionHandler(LastAdminProtectedException.class)
    public ResponseEntity<ErrorEnvelope> handleLastAdminProtected(LastAdminProtectedException ex,
                                                                  HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, LastAdminProtectedException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(SelfStaffLockException.class)
    public ResponseEntity<ErrorEnvelope> handleSelfStaffLock(SelfStaffLockException ex, HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, "SELF_STAFF_LOCK", ex.getMessage(), request);
    }

    @ExceptionHandler(StaffAccountLockedException.class)
    public ResponseEntity<ErrorEnvelope> handleStaffAccountLocked(StaffAccountLockedException ex,
                                                                  HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, StaffAccountLockedException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(StaffRoleNotAvailableException.class)
    public ResponseEntity<ErrorEnvelope> handleStaffRoleNotAvailable(StaffRoleNotAvailableException ex,
                                                                     HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, StaffRoleNotAvailableException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(NotAnInspectorException.class)
    public ResponseEntity<ErrorEnvelope> handleNotAnInspector(NotAnInspectorException ex, HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, NotAnInspectorException.CODE, ex.getMessage(), request);
    }

    // Nothing was committed: safe to retry with the same Idempotency-Key.
    @ExceptionHandler(IdentityProviderUnavailableException.class)
    public ResponseEntity<ErrorEnvelope> handleIdentityProviderUnavailable(IdentityProviderUnavailableException ex,
                                                                           HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "IDENTITY_PROVIDER_UNAVAILABLE",
                "The identity provider is unavailable; try again", request);
    }

    // Organizations (#836). SAME_OPERATOR and ORGANIZATION_REVIEW_STATE_CONFLICT on the review; the applicant's
    // ORGANIZATION_APPLICATION_STATE_CONFLICT.
    @ExceptionHandler(OrganizationReviewConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleOrganizationReviewConflict(OrganizationReviewConflictException ex,
                                                                          HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    // Members, invitations and authorization letters (#837)
    @ExceptionHandler(OrganizationMembershipConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleOrganizationMembershipConflict(
            OrganizationMembershipConflictException ex, HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    @ExceptionHandler(OrganizationApplicationConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleOrganizationApplicationConflict(
            OrganizationApplicationConflictException ex, HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    // Two approvals of the same new tax code at once: the second checker reloads; the review is then a join.
    @ExceptionHandler(DuplicateOrganizationException.class)
    public ResponseEntity<ErrorEnvelope> handleDuplicateOrganization(DuplicateOrganizationException ex,
                                                                     HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, "ORGANIZATION_REVIEW_VERSION_MISMATCH",
                "Another approval created this organization meanwhile; reload the review and decide again", request);
    }

    @ExceptionHandler(OrganizationNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> handleOrganizationNotFound(OrganizationNotFoundException ex,
                                                                    HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(OrganizationPermissionDeniedException.class)
    public ResponseEntity<ErrorEnvelope> handleOrganizationPermissionDenied(OrganizationPermissionDeniedException ex,
                                                                            HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, OrganizationPermissionDeniedException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(TradingRoleMismatchException.class)
    public ResponseEntity<ErrorEnvelope> handleTradingRoleMismatch(TradingRoleMismatchException ex,
                                                                   HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, TradingRoleMismatchException.CODE, ex.getMessage(), request);
    }

    // Consent ledger (#851)
    @ExceptionHandler(ConsentConflictException.class)
    public ResponseEntity<ErrorEnvelope> handleConsentConflict(ConsentConflictException ex,
                                                               HttpServletRequest request) {
        return envelope(HttpStatus.CONFLICT, ex.getReason(), ex.getMessage(), request);
    }

    @ExceptionHandler(ConsentScopeNotOwnedException.class)
    public ResponseEntity<ErrorEnvelope> handleConsentScopeNotOwned(ConsentScopeNotOwnedException ex,
                                                                    HttpServletRequest request) {
        return envelope(HttpStatus.FORBIDDEN, ConsentScopeNotOwnedException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(ConsentNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> handleConsentNotFound(ConsentNotFoundException ex,
                                                               HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, ex.getCode(), ex.getMessage(), request);
    }

    // lookupBankAccountName (#884)
    @ExceptionHandler(BankAccountNotFoundException.class)
    public ResponseEntity<ErrorEnvelope> handleBankAccountNotFound(BankAccountNotFoundException ex,
                                                                   HttpServletRequest request) {
        return envelope(HttpStatus.NOT_FOUND, BankAccountNotFoundException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(DependencyUnavailableException.class)
    public ResponseEntity<ErrorEnvelope> handleDependencyUnavailable(DependencyUnavailableException ex,
                                                                     HttpServletRequest request) {
        return envelope(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "A service this needs is unavailable; try again", request);
    }

    // submitRepresentativeRequest without its letter, or a part over the multipart limits (10 MiB a file).
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorEnvelope> handleMissingPart(MissingServletRequestPartException ex,
                                                           HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", ex.getRequestPartName() + " is required",
                request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorEnvelope> handleUploadTooLarge(MaxUploadSizeExceededException ex,
                                                              HttpServletRequest request) {
        return envelope(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "A file is over 10 MiB", request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorEnvelope> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        return envelope(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", ex.getMessage(), request);
    }
}
