package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.RegistryEntryId;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ListingRepository {
    /** Inserts a new listing; see {@link #save(Listing, String)}. */
    Listing save(Listing listing);

    /**
     * Inserts a new listing and records the createListing Idempotency-Key, unique per seller. A concurrent insert
     * with the same seller and key (or the same listingId) fails with
     * {@link com.agricontract.product.common.exception.WriteConflictException}.
     */
    Listing save(Listing listing, String createIdempotencyKey);

    Optional<Listing> findById(ListingId listingId);

    /** Reads and row-locks the listing until the caller's transaction ends (updateListing). */
    Optional<Listing> lockForEdit(ListingId listingId);

    /**
     * Writes a seller edit of a listing locked by {@link #lockForEdit}: terms, goods, plot copies, inventory, status
     * and close reason. updatedAt moves forward, so the listingVersionToken changes.
     */
    Listing saveEdit(Listing listing);

    Optional<Listing> findBySellerIdAndCreateIdempotencyKey(String sellerId, String createIdempotencyKey);

    /**
     * searchListings: listings a buyer can still reserve from (AVAILABLE or PARTIALLY_COMMITTED, not suspended, D158)
     * that match the filter, in its sort order with listingId as tie-break.
     */
    List<Listing> searchOpen(ListingSearchFilter filter, PageQuery page);

    long countOpen(ListingSearchFilter filter);

    ListingFacets facetsOfOpen(ListingSearchFilter filter);

    /**
     * findListingMatchCandidates (design §8d): open listings of the coffee type with stock left, a minimum order the
     * quantity reaches and a seller organization, by listingId. With requireEudrPass every plot must be PASS.
     *
     * @param limit at most this many rows from {@code offset} on
     */
    List<Listing> findMatchCandidates(MatchCandidateFilter filter, long offset, int limit);

    List<Listing> findBySellerId(String sellerId, PageQuery page);

    /** listSellerListings (#901): the seller's listings matching the filter, in its order. */
    List<Listing> findBySeller(String sellerId, SellerListingFilter filter, PageQuery page);

    long countBySeller(String sellerId, SellerListingFilter filter);

    /** searchListingsForStaff (#901): any status, newest first. */
    List<Listing> findForStaff(StaffListingFilter filter, PageQuery page);

    long countForStaff(StaffListingFilter filter);

    /** suspendListing / unsuspendListing (D158): writes only the suspension; status and version token stay. */
    void saveSuspension(Listing listing);

    /** listSavedListings (#901): the listings this user saved, newest save first, any status. */
    List<Listing> findSavedBy(String userId, PageQuery page);

    long countSavedBy(String userId);

    /** listSellerListings statusCounts (#901): the seller's listings matching {@code nameContains}, per status. */
    Map<ListingStatus, Long> countBySellerPerStatus(String sellerId, String nameContains);

    /**
     * closeListing / reopenListing (#901): writes the status and close reason of a listing locked by
     * {@link #lockForEdit}, and moves its version token on, as a seller edit does.
     *
     * @return the listing as stored, with its new version token
     */
    Listing saveStatus(Listing listing);

    /** Listings whose plots were copied from this registry entry, any status (getMyPlot, #901). */
    List<Listing> findUsingPlot(RegistryEntryId registryEntryId);
    long countBySellerId(String sellerId);

    /**
     * openListingCount (#747): AVAILABLE and PARTIALLY_COMMITTED listings of any member per product, suspended ones
     * included, unlike the marketplace counts. A product without any is absent.
     */
    Map<ProductId, Long> countOpenByProduct(Collection<ProductId> productIds);

    /**
     * Atomic conditional decrement of quantityAvailable (design §8b.2). Applies only while the listing is AVAILABLE
     * or PARTIALLY_COMMITTED, still at {@code versionToken}, not legacy (quantityAvailable = null), has enough stock
     * and the quantity meets minOrderQuantity. The listing becomes PARTIALLY_COMMITTED, or CLOSED as
     * inventory-exhausted when nothing is left.
     *
     * @return false when any condition fails — nothing is changed
     */
    boolean reserveAvailable(ListingId listingId, BigDecimal quantity, String versionToken);

    /**
     * Atomic conditional restore of quantityAvailable; never exceeds the offered quantity. An open listing, or one
     * closed by inventory exhaustion, becomes AVAILABLE when nothing stays reserved and PARTIALLY_COMMITTED otherwise.
     * Any other close (seller, legacy) and PAUSED are kept: only the counter moves (design §8b.1).
     */
    boolean releaseAvailable(ListingId listingId, BigDecimal quantity);
}
