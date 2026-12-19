package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentReadCommand;
import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NoSuchElementException;

// listKycDocumentsForReview (#748): a restricted read like the KYC profile (#155). Audit first, data second; an
// unknown user is 404 and not audited, since nothing was read.
@Service
@RequiredArgsConstructor
public class ListKycDocumentsForReviewUseCaseImpl implements ListKycDocumentsForReviewUseCase {

    private final UserProfileRepository userProfileRepository;
    private final KycDocumentRepository documents;
    private final ReadAuditRepository readAuditRepository;
    private final Clock clock;

    @Override
    public List<KycDocumentResponse> execute(KycDocumentReadCommand command) {
        if (!userProfileRepository.existsById(new UserId(command.targetUserId()))) {
            throw new NoSuchElementException("User not found: " + command.targetUserId());
        }
        readAuditRepository.append(ReadAuditEntry.kycDocumentListRead(command.actorId(), command.actorRole(),
                command.targetUserId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
        return documents.findActiveByUser(command.targetUserId()).stream().map(KycDocumentResponse::from).toList();
    }
}
