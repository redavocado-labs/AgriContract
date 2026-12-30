package com.agricontract.inspection.infrastructure.config;

import com.agricontract.inspection.infrastructure.security.GatewayAuthenticationFilter;
import com.agricontract.inspection.infrastructure.security.InternalServiceAuthenticationFilter;
import org.springframework.core.annotation.Order;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher;

import java.time.Clock;

@Configuration
public class InspectionConfiguration {
    @Bean
    Clock inspectionClock() {
        return Clock.systemUTC();
    }

    @Bean
    @Order(1)
    SecurityFilterChain level2InternalSecurity(HttpSecurity http,
            @Value("${inspection.user-service.internal-secret}") String secret) throws Exception {
        return http.securityMatcher("/internal/v1/inspections/level2-organisations/active")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .addFilterBefore(new InternalServiceAuthenticationFilter(secret),
                        AnonymousAuthenticationFilter.class).build();
    }

    @Bean
    SecurityFilterChain inspectionSecurity(HttpSecurity http,
            @Value("${gateway.internal-secret}") String gatewaySecret) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Preserve the original status only for container ERROR dispatches to /error.
                        .requestMatchers(new AndRequestMatcher(new DispatcherTypeRequestMatcher(DispatcherType.ERROR),
                                new AntPathRequestMatcher("/error"))).permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/dlq/inspection/messages").hasAnyRole("OPERATOR", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/dlq/inspection/messages/*/decision").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/dlq/inspection/messages/*/replay",
                                "/api/v1/admin/dlq/inspection/messages/*/park").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inspections/*/milestones/*/report-files/*")
                                .hasAnyRole("BUYER", "SELLER", "ARBITRATOR", "OPERATOR", "INSPECTOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/inspections/level2/reports/*/file").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inspector/assignments").hasRole("INSPECTOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inspector/assignments/*/report").hasRole("INSPECTOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/inspector/assignments/*/decline").hasRole("INSPECTOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/inspections/*/milestones/*/report-files",
                                "/api/v1/inspections/*/milestones/*/reports").hasRole("INSPECTOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inspections/level2-organisations").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/inspections/level2-organisations").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/inspections/level2-organisations/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/inspections/*/milestones/*/level2").hasAnyRole("BUYER", "SELLER", "ARBITRATOR", "OPERATOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/inspections/level2/commissions").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/inspections/assignments").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/inspections/level2/email-notices",
                                "/api/v1/admin/inspections/level2/reports").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/inspections/level2/commissions/*/case-id",
                                "/api/v1/admin/inspections/level2/reports/*/review",
                                "/api/v1/admin/inspections/level2/commissions/*/manual-report-files",
                                "/api/v1/admin/inspections/level2/commissions/*/manual-reports").hasRole("OPERATOR")
                        .anyRequest().denyAll())
                .addFilterBefore(new GatewayAuthenticationFilter(gatewaySecret), AnonymousAuthenticationFilter.class)
                .build();
    }
}
