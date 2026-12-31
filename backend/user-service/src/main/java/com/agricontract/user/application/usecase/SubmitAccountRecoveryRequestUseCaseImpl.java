package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoverySubmission;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * submitAccountRecoveryRequest (design §14): public, rate limited at the gateway. Every well-formed request is kept and
 * answered the same way, matched to an account or not. The files are stored for the matched account, or for the
 * request's own id when nothing matched, and scanned like KYC files; an OPERATOR cannot approve before that.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmitAccountRecoveryRequestUseCaseImpl implements SubmitAccountRecoveryRequestUseCase {

    private static final Pattern ID_NUMBER = Pattern.compile("^[0-9]{12}$");
    private static final Pattern PHONE = Pattern.compile("^84[0-9]{9,10}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserProfileRepository users;
    private final AccountRecoveryRequestRepository requests;
    private final KycFileStore fileStore;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(AccountRecoverySubmission s) {
        validate(s);
        String requestId = UUID.randomUUID().toString();
        String userId = accountOf(s.accountEmailOrPhone().trim()).orElse(null);
        String owner = userId == null ? requestId : userId;
        String idDocument = store(owner, requestId, "id-document", s.idDocument());
        String businessRegistration = s.businessRegistration() == null ? null
                : store(owner, requestId, "business-registration", s.businessRegistration());
        AccountRecoveryRequest request = AccountRecoveryRequest.submitted(requestId, userId,
                new AccountRecoveryRequest.Submission(s.accountEmailOrPhone().trim(), s.fullName().trim(),
                        s.idNumber(), s.newEmail().trim(), s.newPhone(), idDocument, businessRegistration),
                OrganizationClock.now(clock));
        transactions.inTransaction(() -> requests.insert(request));
        request.getSubmission().fileIds().forEach(fileStore::confirmAttached);
        log.info("event=account_recovery_requested requestId={} matched={}", requestId, userId != null);
    }

    // Only a proven email or phone names an account; staff accounts are recovered by an ADMIN (§13).
    private Optional<String> accountOf(String emailOrPhone) {
        if (emailOrPhone.contains("@")) {
            return users.findTraderIdByVerifiedEmail(emailOrPhone);
        }
        String digits = emailOrPhone.replaceAll("[^0-9]", "");
        return users.findTraderIdByVerifiedPhone(digits.startsWith("0") ? "84" + digits.substring(1) : digits);
    }

    private String store(String owner, String requestId, String part, AccountRecoverySubmission.UploadedFile file) {
        return fileStore.store(owner, requestId + ":" + part, contentType(file), file.size(), file.body()).fileId();
    }

    private static void validate(AccountRecoverySubmission s) {
        requireText("accountEmailOrPhone", s.accountEmailOrPhone(), 254);
        requireText("fullName", s.fullName(), 120);
        requireMatch("idNumber", s.idNumber(), ID_NUMBER, "12 digits");
        requireText("newEmail", s.newEmail(), 254);
        requireMatch("newEmail", s.newEmail().trim(), EMAIL, "an email address");
        requireMatch("newPhone", s.newPhone(), PHONE, "a phone number such as 84912345678");
        if (s.idDocument() == null) {
            throw new KycFileInvalidException("idDocument is required");
        }
        requireFile("idDocument", s.idDocument());
        if (s.businessRegistration() != null) {
            requireFile("businessRegistration", s.businessRegistration());
        }
    }

    private static void requireText(String name, String value, int max) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw new IllegalArgumentException(name + " must be 1 to " + max + " characters");
        }
    }

    private static void requireMatch(String name, String value, Pattern pattern, String expected) {
        if (value == null || !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException(name + " must be " + expected);
        }
    }

    private static void requireFile(String name, AccountRecoverySubmission.UploadedFile file) {
        if (!UploadKycDocumentUseCaseImpl.CONTENT_TYPES.contains(contentType(file))) {
            throw new KycFileInvalidException(name + " must be image/jpeg, image/png or application/pdf");
        }
        if (file.size() < 1) {
            throw new KycFileInvalidException(name + " is empty");
        }
        if (file.size() > UploadKycDocumentUseCaseImpl.MAX_BYTES) {
            throw new KycFileTooLargeException();
        }
    }

    private static String contentType(AccountRecoverySubmission.UploadedFile file) {
        return file.contentType() == null ? "" : file.contentType().split(";")[0].trim().toLowerCase();
    }
}
