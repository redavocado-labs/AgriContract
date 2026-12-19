package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import com.agricontract.user.infrastructure.persistence.entity.ProcessedFileEventJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ProcessedFileEventRepositoryImpl implements ProcessedFileEventRepository {

    static final String FILE_READY = "file.ready";

    private final ProcessedFileEventJpaRepository jpaRepository;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean record(String eventId, String eventType, String fileId, String failureReason) {
        if (jpaRepository.existsById(eventId)) {
            return false;
        }
        try {
            jpaRepository.saveAndFlush(new ProcessedFileEventJpaEntity(eventId, eventType, fileId, failureReason,
                    Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
            return true;
        } catch (DataIntegrityViolationException e) {
            // a concurrent delivery of the same event stored it first
            return false;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RecordedScan> lockScanOf(String fileId) {
        return jpaRepository.lockByFileId(fileId, PageRequest.of(0, 1)).stream().findFirst()
                .map(e -> new RecordedScan(FILE_READY.equals(e.getEventType()), e.getFailureReason()));
    }
}
