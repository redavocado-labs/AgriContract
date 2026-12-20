package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingModerationRepository;
import com.agricontract.product.infrastructure.persistence.entity.ListingModerationEventJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ListingModerationRepositoryImpl implements ListingModerationRepository {

    private final ListingModerationEventJpaRepository jpaRepository;

    @Override
    public Optional<ModerationEvent> findByActorAndKey(String actorId, String idempotencyKey) {
        return jpaRepository.findByActorIdAndIdempotencyKey(actorId, idempotencyKey)
                .map(row -> new ModerationEvent(new ListingId(row.getListingId()), row.getAction(), row.getActorId(),
                        row.getReason(), row.getIdempotencyKey(), row.getOccurredAt().toInstant(ZoneOffset.UTC)));
    }

    @Override
    public void record(ModerationEvent event) {
        try {
            jpaRepository.saveAndFlush(ListingModerationEventJpaEntity.builder()
                    .listingId(event.listingId().value())
                    .action(event.action())
                    .actorId(event.actorId())
                    .reason(event.reason())
                    .idempotencyKey(event.idempotencyKey())
                    .occurredAt(LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)
                            .truncatedTo(ChronoUnit.MICROS))
                    .build());
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Idempotency-Key " + event.idempotencyKey() + " was already used", e);
        }
    }
}
