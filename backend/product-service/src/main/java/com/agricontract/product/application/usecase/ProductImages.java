package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductImageBaseUrl;
import com.agricontract.product.domain.model.vo.ProductImage;
import com.agricontract.product.domain.model.vo.ProductImageStatus;
import com.agricontract.product.domain.repository.ProductImageRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** The public URL of an uploaded image, and which URLs a product may take (design §8c, #839). */
@Component
class ProductImages {

    private static final Pattern IMAGE_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final ProductImageRepository imageRepository;
    private final String urlPrefix;

    ProductImages(ProductImageRepository imageRepository, ProductImageBaseUrl publicBaseUrl) {
        this.imageRepository = imageRepository;
        this.urlPrefix = publicBaseUrl.value().replaceAll("/+$", "") + "/api/v1/product-images/";
    }

    String urlOf(String imageId) {
        return urlPrefix + imageId;
    }

    /**
     * Every URL must be one uploadProductImage returned to this organization (or to this account), or one the product
     * already has. PROCESSING is accepted; FAILED and unknown URLs are a 400.
     *
     * @param current the URLs the product has now, empty for a new product
     */
    void requireUsable(List<String> imageUrls, Collection<String> current, String organizationId, String sellerId) {
        Map<String, String> idByUrl = new LinkedHashMap<>();
        for (String url : imageUrls) {
            if (!current.contains(url)) {
                idByUrl.put(url, imageIdIn(url));
            }
        }
        if (idByUrl.isEmpty()) {
            return;
        }
        Map<String, ProductImage> images = imageRepository
                .findAllById(idByUrl.values().stream().filter(Objects::nonNull).toList()).stream()
                .collect(Collectors.toMap(ProductImage::imageId, Function.identity()));
        idByUrl.forEach((url, imageId) -> {
            ProductImage image = imageId == null ? null : images.get(imageId);
            // one message for unknown and someone else's, so it does not tell whose image it is
            if (image == null || !image.belongsTo(organizationId, sellerId)) {
                throw new IllegalArgumentException("Not an image uploaded by this seller: " + url);
            }
            if (image.status() == ProductImageStatus.FAILED) {
                throw new IllegalArgumentException("The image did not pass the virus scan: " + url);
            }
        });
    }

    private String imageIdIn(String url) {
        if (url == null || !url.startsWith(urlPrefix)) {
            return null;
        }
        String id = url.substring(urlPrefix.length());
        return IMAGE_ID.matcher(id).matches() ? id : null;
    }
}
