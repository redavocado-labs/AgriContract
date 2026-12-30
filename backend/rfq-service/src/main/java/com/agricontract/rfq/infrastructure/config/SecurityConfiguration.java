package com.agricontract.rfq.infrastructure.config;

import com.agricontract.rfq.infrastructure.security.GatewayIdentityFilter;
import com.agricontract.rfq.infrastructure.security.InternalServiceAuthenticationFilter;
import com.agricontract.web.error.ErrorEnvelope;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher;

/**
 * /internal/** only with X-Internal-Secret (service-to-service, never routed by the gateway); /api/v1/rfqs/** only
 * with the gateway identity and role BUYER; /api/v1/admin/dlq/rfq/** with OPERATOR or ADMIN.
 * The organization checks (D132) run in the use cases.
 */
@Configuration
public class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain internalSecurity(HttpSecurity http, ObjectMapper json,
                                         @Value("${service.internal-secret:}") String secret) throws Exception {
        return http.securityMatcher("/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/internal/v1/rfqs/*/summary").hasAuthority("SERVICE_INTERNAL")
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> write(json, request, response, 401,
                                "Unauthorized", "UNAUTHORIZED"))
                        .accessDeniedHandler((request, response, ex) -> write(json, request, response, 403,
                                "Forbidden", "FORBIDDEN")))
                .addFilterBefore(new InternalServiceAuthenticationFilter(secret), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json,
                                 @Value("${gateway.internal-secret}") String secret) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a
                        .requestMatchers(new AndRequestMatcher(new DispatcherTypeRequestMatcher(DispatcherType.ERROR),
                                new AntPathRequestMatcher("/error"))).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/api/v1/rfqs", "/api/v1/rfqs/**").hasRole("BUYER")
                        // Dead letters (#1086): DeadLetterController checks the exact role of each operation
                        .requestMatchers("/api/v1/admin/dlq/rfq/**").hasAnyRole("OPERATOR", "ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) -> write(json, request, response, 401,
                                "Unauthorized", "UNAUTHORIZED"))
                        .accessDeniedHandler((request, response, ex) -> write(json, request, response, 403,
                                "Forbidden", "FORBIDDEN")))
                .addFilterBefore(new GatewayIdentityFilter(secret), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void write(ObjectMapper json, HttpServletRequest request, HttpServletResponse response, int status,
                              String error, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        String trace = request.getHeader("X-Correlation-Id");
        json.writeValue(response.getOutputStream(), new ErrorEnvelope(Instant.now(), status, error, code, error,
                request.getRequestURI(), trace == null || trace.isBlank() ? UUID.randomUUID().toString() : trace));
    }
}
