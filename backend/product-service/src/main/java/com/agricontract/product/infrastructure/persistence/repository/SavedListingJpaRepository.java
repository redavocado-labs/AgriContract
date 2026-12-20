package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.SavedListingJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface SavedListingJpaRepository extends JpaRepository<SavedListingJpaEntity, Long> {

    // a second save of the same listing, also a concurrent one, keeps the first row
    @Modifying
    @Query(value = """
            INSERT IGNORE INTO saved_listings (user_id, listing_id, saved_at)
            VALUES (:userId, :listingId, :savedAt)
            """, nativeQuery = true)
    int insertIgnore(@Param("userId") String userId, @Param("listingId") String listingId,
                     @Param("savedAt") LocalDateTime savedAt);

    @Modifying
    @Query("DELETE FROM SavedListingJpaEntity s WHERE s.userId = :userId AND s.listingId = :listingId")
    int deleteSaved(@Param("userId") String userId, @Param("listingId") String listingId);

    @Query("SELECT s.listingId FROM SavedListingJpaEntity s WHERE s.userId = :userId AND s.listingId IN :listingIds")
    List<String> findSavedAmong(@Param("userId") String userId, @Param("listingIds") Collection<String> listingIds);
}
