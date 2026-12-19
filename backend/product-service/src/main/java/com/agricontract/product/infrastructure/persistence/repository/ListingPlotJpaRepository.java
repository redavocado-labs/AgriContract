package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ListingPlotJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface ListingPlotJpaRepository extends JpaRepository<ListingPlotJpaEntity, ListingPlotJpaEntity.Key> {

    List<ListingPlotJpaEntity> findByListingIdInOrderByListingIdAscHouseholdLabelAsc(Collection<String> listingIds);

    @Query("select distinct p.listingId from ListingPlotJpaEntity p where p.sourceRegistryEntryId = :registryEntryId")
    List<String> findListingIdsBySource(@Param("registryEntryId") String registryEntryId);
}
