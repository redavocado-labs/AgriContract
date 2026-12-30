package com.agricontract.product.domain.model;

import com.agricontract.product.domain.model.vo.ProductId;
import lombok.Getter;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;

// Aggregate Root
@Getter
public class Product {

    private static final int MIN_IMAGES = 1;
    private static final int MAX_IMAGES = 5;

    private ProductId productId;
    private String name;
    private String unit;
    private String categoryId;
    private List<String> images;
    // seller-declared season data (design §8c), all optional; frozen into contract goods snapshots via the listing
    private Integer cropYear;
    private String harvestSeason;
    // free-text commitments for future goods, not certificates the platform verified
    private List<String> certifications;
    // owner (design §8c, D169), set when the product is created: the organization, or the account that created it while
    // the seller is in none. Both null on a product from before owners were stored.
    private String sellerOrganizationId;
    private String createdBy;
    // archiveProduct (#747): hidden from the picker for good, an edit does not bring it back; null = in use
    private Instant archivedAt;

    private Product() {
    }

    public static Product reconstruct(ProductId productId, String name, String unit,
                                       String categoryId, List<String> images,
                                       Integer cropYear, String harvestSeason, List<String> certifications) {
        Product product = new Product();
        product.productId = productId;
        product.name = name;
        product.unit = unit;
        product.categoryId = categoryId;
        product.images = images;
        product.cropYear = cropYear;
        product.harvestSeason = harvestSeason;
        product.certifications = certifications;
        return product;
    }

    public static Product create(ProductId productId, String name, String unit,
                                  String categoryId, List<String> images,
                                  Integer cropYear, String harvestSeason, List<String> certifications) {
        validateImages(images);
        Product product = new Product();
        product.productId = productId;
        product.name = name;
        product.unit = unit;
        product.categoryId = categoryId;
        product.images = images;
        product.cropYear = cropYear;
        product.harvestSeason = blankToNull(harvestSeason);
        product.certifications = certifications == null ? null : List.copyOf(certifications);
        return product;
    }

    /** @param sellerOrganizationId null when the creating seller is in no organization */
    public void belongsTo(String sellerOrganizationId, String createdBy) {
        this.sellerOrganizationId = sellerOrganizationId;
        this.createdBy = createdBy;
    }

    /** Restores the stored state; see {@link #archive}. */
    public void archivedSince(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    /** No new listing can use it from now on; the listings and contracts that do are untouched. */
    public void archive(Instant now) {
        if (isArchived()) {
            throw new IllegalStateException("Product " + productId.value() + " is already archived");
        }
        this.archivedAt = now;
    }

    public boolean hasOwner() {
        return sellerOrganizationId != null || createdBy != null;
    }

    /** The organization decides when the product has one; its creator has no right of their own then. */
    public boolean isOwnedBy(String organizationId, String userId) {
        return sellerOrganizationId != null
                ? sellerOrganizationId.equals(organizationId)
                : createdBy != null && createdBy.equals(userId);
    }

    /**
     * Replaces every writable field. Images have no identity: full replace only, no add/remove of individual entries.
     */
    public void edit(String name, String unit, String categoryId, List<String> images,
                     Integer cropYear, String harvestSeason, List<String> certifications) {
        validateImages(images);
        this.name = name;
        this.unit = unit;
        this.categoryId = categoryId;
        this.images = images;
        this.cropYear = cropYear;
        this.harvestSeason = blankToNull(harvestSeason);
        this.certifications = certifications == null ? null : List.copyOf(certifications);
    }

    public String getCoverImageUrl() {
        return this.images.get(0);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void validateImages(List<String> images) {
        if (images == null || images.size() < MIN_IMAGES) {
            throw new IllegalArgumentException("Product must have at least " + MIN_IMAGES + " image");
        }
        if (images.size() > MAX_IMAGES) {
            throw new IllegalArgumentException("Product must have at most " + MAX_IMAGES + " images");
        }
        if (new LinkedHashSet<>(images).size() != images.size()) {
            throw new IllegalArgumentException("Product images must not contain duplicates");
        }
        for (String url : images) {
            if (!isValidUrl(url)) {
                throw new IllegalArgumentException("Invalid image URL: " + url);
            }
        }
    }

    private static boolean isValidUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(url);
            return uri.isAbsolute()
                    && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
