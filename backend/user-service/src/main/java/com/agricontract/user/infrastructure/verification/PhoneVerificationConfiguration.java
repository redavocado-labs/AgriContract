package com.agricontract.user.infrastructure.verification;

import com.agricontract.user.domain.model.PhoneVerificationPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PhoneVerificationProperties.class)
public class PhoneVerificationConfiguration {

    @Bean
    PhoneVerificationPolicy phoneVerificationPolicy(PhoneVerificationProperties properties) {
        return new PhoneVerificationPolicy(properties.expirySeconds(), properties.maxAttempts(),
                properties.resendCooldownSeconds());
    }
}
