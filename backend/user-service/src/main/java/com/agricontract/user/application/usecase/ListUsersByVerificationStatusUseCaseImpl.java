package com.agricontract.user.application.usecase;

import java.util.Map;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.application.dto.KycQueueItemResponse;
import com.agricontract.user.application.dto.ListUsersByVerificationStatusCommand;
import com.agricontract.user.application.dto.KycQueueResult;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListUsersByVerificationStatusUseCaseImpl implements ListUsersByVerificationStatusUseCase {
    private final UserProfileRepository userProfileRepository;
    private final KycDocumentRepository documents;

    // No status given means the review queue, i.e. PENDING.
    @Override
    public KycQueueResult execute(ListUsersByVerificationStatusCommand command) {
        VerificationStatus effectiveStatus = command.status() != null ? command.status() : VerificationStatus.PENDING;
        String q = command.q() == null || command.q().isBlank() ? null : command.q().trim();
        UserProfileRepository.KycQueueFilter filter = new UserProfileRepository.KycQueueFilter(q, command.role());
        List<UserProfile> found = userProfileRepository.findKycQueue(effectiveStatus, filter, command.newestFirst(),
                command.page(), command.size());
        Map<String, Long> documentCounts = documents.countActiveByUsers(
                found.stream().map(p -> p.getUserId().value()).toList());
        Map<VerificationStatus, Long> statusCounts = userProfileRepository.countKycQueue(filter);
        List<KycQueueItemResponse> content = found.stream().map(p -> KycQueueItemResponse.from(p,
                documentCounts.getOrDefault(p.getUserId().value(), 0L))).toList();
        return new KycQueueResult(new PageResult<>(content, command.page(), command.size(),
                statusCounts.getOrDefault(effectiveStatus, 0L)), statusCounts);
    }
}
