package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RepresentativeRequestCommand;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.NoticeTokens;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.RepresentativeRequest;
import com.agricontract.user.domain.model.vo.RepresentativeRequestType;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationNoticeTokenRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.RepresentativeRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * submitRepresentativeRequest (design §10.5): a legal representative without an account withdraws or denies an
 * authorization with a signed letter. Public; rate limited per IP at the gateway. Every well-formed request is
 * answered 202 the same way, whether or not the tax code has an organization: an OPERATOR checks name and ID against
 * the business registration and then suspends the member (suspendOrganizationMemberEmergency).
 *
 * <p>The files belong to no account. file-service needs an uploader id, so the request's own id stands for it.
 * A notice link's token, once used, tells the OPERATOR which member the notice was about. A tax code of another
 * organization does not use it up, so the corrected form still names the member.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmitRepresentativeRequestUseCaseImpl implements SubmitRepresentativeRequestUseCase {

    static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "application/pdf");

    private final KycFileStore fileStore;
    private final OrganizationRepository organizations;
    private final OrganizationReviewRepository reviews;
    private final RepresentativeRequestRepository requests;
    private final OrganizationNoticeTokenRepository noticeTokens;
    private final OrganizationAuditRepository audit;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(RepresentativeRequestCommand c) {
        RepresentativeRequestType type = validate(c);
        String requestId = UUID.randomUUID().toString();
        List<String> documentIds = new ArrayList<>();
        documentIds.add(store(requestId, "letter", c.letter()));
        if (c.identityDocument() != null) {
            documentIds.add(store(requestId, "identity", c.identityDocument()));
        }
        transactions.inTransaction(() -> {
            Instant now = OrganizationClock.now(clock);
            String organizationId = organizations.findByTaxCode(c.taxCode()).map(Organization::getOrganizationId)
                    .orElse(null);
            String memberUserId = Optional.ofNullable(blankToNull(c.noticeToken()))
                    .flatMap(token -> noticeTokens.use(NoticeTokens.hash(token), organizationId, now))
                    .map(OrganizationNoticeTokenRepository.NoticeTarget::memberUserId)
                    .orElse(null);
            OrganizationReview review = OrganizationReview.ofRepresentativeRequest(UUID.randomUUID().toString(),
                    c.taxCode(), organizationId, now);
            reviews.insert(review);
            requests.insert(new RepresentativeRequest(requestId, review.getReviewId(), c.taxCode(), organizationId,
                    c.representativeName().trim(), c.contact().trim(), type, blankToNull(c.memberName()),
                    memberUserId, documentIds, now));
            audit.append(new OrganizationAuditEvent(requestId, "PUBLIC", "REPRESENTATIVE_REQUEST_RECEIVED",
                    organizationId, null, review.getReviewId(), null,
                    Map.of("requestType", type.name(), "documentIds", documentIds), now));
            log.info("event=representative_request_received reviewId={} organizationId={} type={}",
                    review.getReviewId(), organizationId, type);
        });
        documentIds.forEach(fileStore::confirmAttached);
    }

    private String store(String requestId, String part, RepresentativeRequestCommand.UploadedFile file) {
        String contentType = file.contentType() == null ? "" : file.contentType().split(";")[0].trim().toLowerCase();
        return fileStore.store(requestId, requestId + ":" + part, contentType, file.size(), file.body()).fileId();
    }

    private static RepresentativeRequestType validate(RepresentativeRequestCommand c) {
        if (c.taxCode() == null || !OrganizationApplication.TAX_CODE.matcher(c.taxCode()).matches()) {
            throw new IllegalArgumentException("taxCode must be 10 digits, optionally followed by -NNN");
        }
        requireLength("representativeName", c.representativeName(), 1, 200);
        requireLength("contact", c.contact(), 5, 200);
        if (c.memberName() != null && c.memberName().length() > 200) {
            throw new IllegalArgumentException("memberName is at most 200 characters");
        }
        if (c.noticeToken() != null && c.noticeToken().length() > 200) {
            throw new IllegalArgumentException("noticeToken is at most 200 characters");
        }
        RepresentativeRequestType type;
        try {
            type = RepresentativeRequestType.valueOf(String.valueOf(c.requestType()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("requestType must be REVOKE_AUTHORIZATION, DENY_AUTHORIZATION or"
                    + " SUSPEND_MEMBER");
        }
        if (c.letter() == null) {
            throw new KycFileInvalidException("letter is required: the signed letter, PDF or image");
        }
        checkFile("letter", c.letter());
        if (c.identityDocument() != null) {
            checkFile("identityDocument", c.identityDocument());
        }
        return type;
    }

    private static void checkFile(String name, RepresentativeRequestCommand.UploadedFile file) {
        String type = file.contentType() == null ? "" : file.contentType().split(";")[0].trim().toLowerCase();
        if (!CONTENT_TYPES.contains(type)) {
            throw new KycFileInvalidException(name + " must be image/jpeg, image/png or application/pdf");
        }
        if (file.size() < 1) {
            throw new KycFileInvalidException(name + " is empty");
        }
        if (file.size() > UploadKycDocumentUseCaseImpl.MAX_BYTES) {
            throw new KycFileTooLargeException();
        }
    }

    private static void requireLength(String name, String value, int min, int max) {
        if (value == null || value.trim().length() < min || value.length() > max) {
            throw new IllegalArgumentException(name + " must be " + min + " to " + max + " characters");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
