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
import org.springframework.web.client.RestClient;

@Configuration
public class RfqConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    MembershipClient membershipClient(RestClient.Builder builder,
                                      @Value("${user-service.url}") String url,
                                      @Value("${service.internal-secret}") String secret,
                                      @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                      @Value("${internal-http.read-timeout-ms:3000}") int read) {
        return new MembershipClient(new InternalHttp(builder, "user-service", url, secret, connect, read));
    }

    @Bean
    ConsentClient consentClient(RestClient.Builder builder,
                                @Value("${user-service.url}") String url,
                                @Value("${service.internal-secret}") String secret,
                                @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                @Value("${internal-http.read-timeout-ms:3000}") int read) {
        return new ConsentClient(new InternalHttp(builder, "user-service", url, secret, connect, read));
    }

    @Bean
    MatchCandidateClient matchCandidateClient(RestClient.Builder builder,
                                              @Value("${product-service.url}") String url,
                                              @Value("${service.internal-secret}") String secret,
                                              @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                              @Value("${internal-http.match-read-timeout-ms:10000}") int read) {
        return new MatchCandidateClient(new InternalHttp(builder, "product-service", url, secret, connect, read));
    }

    @Bean
    ReputationClient reputationClient(RestClient.Builder builder,
                                      @Value("${reputation-service.url}") String url,
                                      @Value("${service.internal-secret}") String secret,
                                      @Value("${internal-http.connect-timeout-ms:1000}") int connect,
                                      @Value("${internal-http.read-timeout-ms:3000}") int read) {
        return new ReputationClient(new InternalHttp(builder, "reputation-service", url, secret, connect, read));
    }
}
