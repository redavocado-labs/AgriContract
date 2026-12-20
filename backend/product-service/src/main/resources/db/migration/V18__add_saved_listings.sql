-- Saved listings (#901 listSavedListings / saveListing / unsaveListing). Per buyer ACCOUNT (userId, listingId), not
-- per organization: a bookmark is personal (answer Q2 on #901). Additive only.
CREATE TABLE saved_listings
(
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    VARCHAR(255) NOT NULL,
    listing_id VARCHAR(255) NOT NULL,
    saved_at   DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT uk_saved_listings_user_listing UNIQUE (user_id, listing_id),
    CONSTRAINT fk_saved_listings_listing FOREIGN KEY (listing_id) REFERENCES listings (listing_id),
    INDEX idx_saved_listings_user_saved (user_id, saved_at)
);
