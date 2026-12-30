package com.agricontract.product.infrastructure.config;

import com.agricontract.product.application.dto.ProductImageBaseUrl;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Product image settings (#839), from product.image.* in application.yml. */
@Configuration
public class ProductImageConfig {

    @Bean
    ProductImageBaseUrl productImageBaseUrl(@Value("${product.image.public-base-url}") String publicBaseUrl) {
        return new ProductImageBaseUrl(publicBaseUrl);
    }
}
