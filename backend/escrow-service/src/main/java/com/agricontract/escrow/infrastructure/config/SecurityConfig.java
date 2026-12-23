package com.agricontract.escrow.infrastructure.config;

import com.agricontract.escrow.infrastructure.web.EscrowStatementController;
import com.agricontract.escrow.infrastructure.web.EscrowStatementErrors;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/actuator/health",
            "/actuator/info",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"
    };

    @Value("${gateway.internal-secret}")
    private String gatewaySecret;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, EscrowStatementErrors statementErrors)
            throws Exception {
        var escrows = new AntPathRequestMatcher("/api/v1/escrows/**");

        http
                .csrf(CsrfConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // The servlet container re-dispatches sendError (400 missing header, 404, 405) to /error as an ERROR
                        // dispatch without the request's authentication; let only that through so the client gets the real
                        // status instead of an empty 403 (#429). An ordinary request or forward to /error keeps the rules below.
                        .requestMatchers(new AndRequestMatcher(new DispatcherTypeRequestMatcher(DispatcherType.ERROR),
                                new AntPathRequestMatcher("/error"))).permitAll()
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(EscrowStatementController.PATH, "/api/v1/escrows/summary",
                                "/api/v1/escrows/entries").hasAnyRole("BUYER", "SELLER")
                        .requestMatchers("/api/v1/escrows/contracts/*").hasAnyRole("BUYER", "SELLER", "OPERATOR")
                        .requestMatchers("/api/v1/escrows/failed-legs").hasRole("OPERATOR")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(exceptions -> exceptions
                        .defaultAccessDeniedHandlerFor(statementErrors, escrows)
                        .defaultAccessDeniedHandlerFor(new AccessDeniedHandlerImpl(), AnyRequestMatcher.INSTANCE))
                .addFilterBefore(new HeaderAuthenticationFilter(gatewaySecret), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
