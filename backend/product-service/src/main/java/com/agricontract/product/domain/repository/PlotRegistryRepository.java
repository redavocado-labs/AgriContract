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

    /** The seller's live plot with this household label; a deleted plot no longer holds its label (D113). */
    Optional<PlotRegistryEntry> findBySellerIdAndHouseholdLabel(String sellerId, String householdLabel);

    List<PlotRegistryEntry> findAllById(Collection<RegistryEntryId> registryEntryIds);

    /**
     * One page of the seller's own live entries (deleted ones left out, D113), newest import first; equal import times
     * keep a stable order by id.
     */
    default List<PlotRegistryEntry> findBySellerIdNewestFirst(String sellerId, PageQuery page) {
        return findBySellerIdNewestFirst(sellerId, PlotFilter.NONE, page);
    }

    /** Same order, only the entries matching {@code filter} (listMyPlots filters, #901). */
    List<PlotRegistryEntry> findBySellerIdNewestFirst(String sellerId, PlotFilter filter, PageQuery page);

    // live entries only, like findBySellerIdNewestFirst
    default long countBySellerId(String sellerId) {
        return countBySellerId(sellerId, PlotFilter.NONE);
    }

    long countBySellerId(String sellerId, PlotFilter filter);

    /**
     * Insert only — a concurrent insert of the same (sellerId, householdLabel) violates the unique key
     * and surfaces as DuplicatePlotHouseholdException; any other integrity error is not translated.
     */
    PlotRegistryEntry create(PlotRegistryEntry entry);

    PlotRegistryEntry update(PlotRegistryEntry entry);

    /**
     * Geo check timeout: PENDING → UNVERIFIED for entries whose current geo check started before {@code cutoff}
     * (registration, shape edit or the forest baseline loader's re-check, D127). Conditional on the
     * row still being PENDING, so overlapping runs or a late check result change each row at most once.
     *
     * @param at when the check gave up, stored as the time the geo check finished
     * @return number of entries moved
     */
    int markUnverifiedGeoCheckStartedBefore(Instant cutoff, Instant at);

    /**
     * PENDING entries to check, at most {@code limit}: never-attempted first, then least recently attempted, then
     * oldest import. Entries the check cannot answer yet rotate behind the others instead of filling every batch.
     */
    List<PlotRegistryEntry> findPendingGeoCheck(int limit);

    /** Stamps the entries still PENDING as picked up by the geo check at {@code attemptedAt}. */
    void markGeoCheckAttempted(Collection<RegistryEntryId> registryEntryIds, Instant attemptedAt);

    /**
     * Stores a geo check result and its audit record together. Conditional on the entry still being live and PENDING
     * with the shape that was checked (D113: the hash, and the declared area of a POINT), so a result that lost the
     * race with the timeout, an edit, a delete or another instance is dropped and leaves no audit record.
     *
     * @return whether the result was applied
     */
    boolean recordGeoCheck(GeoRiskCheck check);

    /**
     * Stores a province cross-check result and its audit record together, in the caller's transaction. Conditional on
     * the entry still being live with the shape (D113) and declared province that were compared, so a result
     * overtaken by an edit or a delete is dropped and leaves no audit record. Applying it holds the row lock until
     * the transaction ends.
     *
     * @return whether the result was applied
     */
    boolean recordProvinceCheck(ProvinceCheck check);

    /**
     * Other sellers' live plots (a deleted plot is never compared, D113) of any type that may overlap {@code geometry} (UC12): those touching its extent grown by the
     * largest POINT circle. A pre-filter on the spatial index; the overlap rule itself decides.
     */
    List<PlotRegistryEntry> findOtherSellersNear(String sellerId, PlotGeometry geometry);

    /**
     * Holds a write lock on the plot until the transaction ends. Taken before a review of the plot is opened or
     * extended, so two checks of the same plot (registration and the forest job) never open two reviews.
     */
    void lockForReview(RegistryEntryId registryEntryId);

    /**
     * The entry, deleted or not, holding the same write lock as {@link #lockForReview} until the transaction ends. An
     * edit or delete takes it, so it never races a review being opened on the plot (D111/D113).
     */
    Optional<PlotRegistryEntry> lockById(RegistryEntryId registryEntryId);
}
