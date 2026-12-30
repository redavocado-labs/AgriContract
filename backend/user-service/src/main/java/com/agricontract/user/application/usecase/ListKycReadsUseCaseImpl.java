package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycReadRow;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

// listKycReads (ADMIN): who opened which KYC record, newest first. The rows hold no KYC data, so this read is not
// itself audited.
@Service
@RequiredArgsConstructor
public class ListKycReadsUseCaseImpl implements ListKycReadsUseCase {

    private final ReadAuditRepository readAudit;

    @Override
    public PageResult<KycReadRow> execute(String actorId, Instant from, Instant to, int page, int size) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("from must be before to");
        }
        UserProfileRepository.PageSlice<ReadAuditEntry> found = readAudit.search(actorId, from, to, page, size);
        return new PageResult<>(found.content().stream().map(KycReadRow::from).toList(), page, size,
                found.totalElements());
    }
}
