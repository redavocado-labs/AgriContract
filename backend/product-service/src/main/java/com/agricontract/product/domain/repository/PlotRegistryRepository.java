package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoRiskCheck;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.RegistryEntryId;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlotRegistryRepository {

    Optional<PlotRegistryEntry> findBySellerIdAndHouseholdLabel(String sellerId, String householdLabel);

    List<PlotRegistryEntry> findAllById(Collection<RegistryEntryId> registryEntryIds);

    /** One page of the seller's own entries, newest import first; equal import times keep a stable order by id. */
    List<PlotRegistryEntry> findBySellerIdNewestFirst(String sellerId, PageQuery page);

    long countBySellerId(String sellerId);

    /**
     * Insert only — a concurrent insert of the same (sellerId, householdLabel) violates the unique key
     * and surfaces as DuplicatePlotHouseholdException; any other integrity error is not translated.
     */
    PlotRegistryEntry create(PlotRegistryEntry entry);

    PlotRegistryEntry update(PlotRegistryEntry entry);

    /**
     * Geo check timeout: PENDING → UNVERIFIED for entries last imported before {@code cutoff}. Conditional on the
     * row still being PENDING, so overlapping runs or a late check result change each row at most once.
     *
     * @return number of entries moved
     */
    int markUnverifiedImportedBefore(Instant cutoff);

    /**
     * PENDING entries to check, at most {@code limit}: never-attempted first, then least recently attempted, then
     * oldest import. Entries the check cannot answer yet rotate behind the others instead of filling every batch.
     */
    List<PlotRegistryEntry> findPendingGeoCheck(int limit);

    /** Stamps the entries still PENDING as picked up by the geo check at {@code attemptedAt}. */
    void markGeoCheckAttempted(Collection<RegistryEntryId> registryEntryIds, Instant attemptedAt);

    /**
     * Stores a geo check result and its audit record together. Conditional on the entry still being PENDING with the
     * geometry that was checked, so a result that lost the race with the timeout, a re-import or another instance is
     * dropped and leaves no audit record.
     *
     * @return whether the result was applied
     */
    boolean recordGeoCheck(GeoRiskCheck check);

    /**
     * Stores a province cross-check result and its audit record together. Conditional on the entry still having the
     * geometry and declared province that were compared, so a result overtaken by a concurrent re-import is dropped
     * and leaves no audit record.
     *
     * @return whether the result was applied
     */
    boolean recordProvinceCheck(ProvinceCheck check);

    /**
     * Other sellers' plots that may overlap {@code geometry} (UC12): polygons whose shape intersects it, or, for a
     * point, points within {@code pointRadiusMeters}. A pre-filter on the spatial index; the overlap rule itself
     * decides.
     */
    List<PlotRegistryEntry> findOtherSellersNear(String sellerId, PlotGeometry geometry, double pointRadiusMeters);

    /**
     * Holds a write lock on the plot until the transaction ends. Taken before a review of the plot is opened or
     * extended, so two checks of the same plot (registration and the forest job) never open two reviews.
     */
    void lockForReview(RegistryEntryId registryEntryId);
}
