-- Uploaded product images (#839, design §8c). Additive only: products keep their image URLs as they are, and an image
-- URL pasted before this migration has no row here.
--
-- file_id is file-service's; image_id is what the public URL carries, so the file id never leaves the service.
-- seller_organization_id follows products (V23): NULL when the seller is in no organization, whose own account
-- (uploaded_by) then holds the image.
CREATE TABLE product_image
(
    image_id               CHAR(36)     NOT NULL,
    file_id                CHAR(36)     NOT NULL,
    seller_organization_id VARCHAR(36)  NULL,
    uploaded_by            VARCHAR(255) NOT NULL,
    idempotency_key        CHAR(36)     NOT NULL,
    status                 VARCHAR(20)  NOT NULL,
    content_type           VARCHAR(100) NOT NULL,
    file_size              BIGINT       NOT NULL,
    uploaded_at            DATETIME(6)  NOT NULL,
    scanned_at             DATETIME(6)  NULL,
    failure_reason         VARCHAR(500) NULL,

    PRIMARY KEY (image_id),
    UNIQUE KEY uk_product_image_file (file_id),
    -- one image per seller and Idempotency-Key: a repeat returns the stored answer
    UNIQUE KEY uk_product_image_uploader_key (uploaded_by, idempotency_key),
    CONSTRAINT chk_product_image_status CHECK (status IN ('PROCESSING', 'READY', 'FAILED'))
);
