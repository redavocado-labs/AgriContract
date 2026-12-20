package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.SavedListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class SavedListingRepositoryImpl implements SavedListingRepository {

    private final SavedListingJpaRepository jpaRepository;

    @Override
    @Transactional
    public void save(String userId, ListingId listingId, Instant savedAt) {
        jpaRepository.insertIgnore(userId, listingId.value(),
                LocalDateTime.ofInstant(savedAt, ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS));
    }

    @Override
    @Transactional
    public void remove(String userId, ListingId listingId) {
        jpaRepository.deleteSaved(userId, listingId.value());
    }

    @Override
    public Set<ListingId> savedAmong(String userId, Collection<ListingId> listingIds) {
        if (listingIds.isEmpty()) {
            return Set.of();
        }
        return jpaRepository.findSavedAmong(userId, listingIds.stream().map(ListingId::value).distinct().toList())
                .stream().map(ListingId::new).collect(Collectors.toSet());
    }
}
