package com.agricontract.rfq.infrastructure.config;

import com.agricontract.rfq.infrastructure.client.ConsentClient;
import com.agricontract.rfq.infrastructure.client.InternalHttp;
import com.agricontract.rfq.infrastructure.client.MatchCandidateClient;
import com.agricontract.rfq.infrastructure.client.MembershipClient;
import com.agricontract.rfq.infrastructure.client.ReputationClient;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RfqConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    MembershipClient membershipClient(@Value("${user-service.url}") String url,
                                      @Value("${service.internal-secret}") String secret,
                                      @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                      @Value("${internal-http.read-timeout-ms:3000}") int read) {
        return new MembershipClient(new InternalHttp("user-service", url, secret, connect, read));
    }

    @Bean
    ConsentClient consentClient(@Value("${user-service.url}") String url,
                                @Value("${service.internal-secret}") String secret,
                                @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                @Value("${internal-http.read-timeout-ms:3000}") int read) {
        return new ConsentClient(new InternalHttp("user-service", url, secret, connect, read));
    }

    @Bean
    MatchCandidateClient matchCandidateClient(@Value("${product-service.url}") String url,
                                              @Value("${service.internal-secret}") String secret,
                                              @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                              @Value("${internal-http.match-read-timeout-ms:10000}") int read) {
        return new MatchCandidateClient(new InternalHttp("product-service", url, secret, connect, read));
    }

    @Bean
    ReputationClient reputationClient(@Value("${reputation-service.url}") String url,
                                      @Value("${service.internal-secret}") String secret,
                                      @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                      @Value("${internal-http.read-timeout-ms:3000}") int read) {
        return new ReputationClient(new InternalHttp("reputation-service", url, secret, connect, read));
    }
}
