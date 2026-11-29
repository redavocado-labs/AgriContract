package com.agricontract.product.infrastructure.config;

import com.agricontract.product.domain.service.PlotOverlapDetector;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** UC12 overlap rule values (design §2.3c, D104), from plot.review.* in application.yml. */
@Configuration
public class PlotReviewConfig {

    @Bean
    PlotOverlapDetector plotOverlapDetector(@Value("${plot.review.min-overlap-percent}") double minOverlapPercent,
                                            @Value("${plot.review.min-point-distance-meters}")
                                            double minPointDistanceMeters) {
        return new PlotOverlapDetector(minOverlapPercent, minPointDistanceMeters);
    }
}
