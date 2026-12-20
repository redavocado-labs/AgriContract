package com.agricontract.gateway.config;

import com.agricontract.gateway.infrastructure.security.KeycloakRealmRoleConverter;
import com.agricontract.gateway.infrastructure.web.GatewayErrorResponses;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    // Public detail routes only match real identifiers, so static siblings such as /listings/seller
    // or /products/mine fall through to the authenticated default instead of being exposed anonymously.
    private static final String UUID = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final String COMMODITY = "[A-Z][A-Z_]*";
    private static final String ENUM_CODE = "[A-Z][A-Z_]*";

    /**
     * /internal/** is answered with 404 before any bearer token is parsed: this chain has no resource
     * server, so a missing, invalid or valid token all get the same response and nothing is forwarded.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityWebFilterChain internalRouteFilterChain(ServerHttpSecurity http) {
        return http
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/internal", "/internal/**"))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchanges -> exchanges.anyExchange().denyAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((exchange, ex) -> notFound(exchange))
                        .accessDeniedHandler((exchange, ex) -> notFound(exchange))
                )
                .build();
    }

    /**
     * Callers that never carry a user JWT (gateway design 3.1 and 3.4): the External Verifier lock/unlock routes,
     * authenticated by the ES256 signature in the body at bank-service, and audit-hash, authenticated by
     * X-Api-Key at audit-service, plus the document-signing certificate of the public "verify document
     * signature" page (#1024, security: []). No resource server here, so a stray Authorization header is
     * neither validated nor forwarded, and no X-User-* identity is injected: a signed-in visitor with an
     * expired token still reads the page. Any other method on these paths is 404.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 1)
    public SecurityWebFilterChain externalCallerFilterChain(ServerHttpSecurity http) {
        return http
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers(
                        "/api/v1/security/emergency-lock",
                        "/api/v1/security/emergency-unlock",
                        "/api/v1/security/audit-hash",
                        "/api/v1/public/document-signing-certificate"))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/security/emergency-lock",
                                "/api/v1/security/emergency-unlock").permitAll()
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/security/audit-hash",
                                "/api/v1/public/document-signing-certificate").permitAll()
                        .anyExchange().denyAll()
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((exchange, ex) -> notFound(exchange))
                        .accessDeniedHandler((exchange, ex) -> notFound(exchange))
                )
                .build();
    }

    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(Customizer.withDefaults())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/actuator/health", "/actuator/info").permitAll()
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/listings",
                                "/api/v1/listings/{listingId:" + UUID + "}",
                                "/api/v1/products/{productId:" + UUID + "}",
                                // Reference prices; the upper-case commodity keeps /prices/manual off the public rule.
                                "/api/v1/prices/{commodity:" + COMMODITY + "}/{province}",
                                "/api/v1/prices/{commodity:" + COMMODITY + "}/{province}/items",
                                // #943 (#902): price history and the overview of every commodity and province.
                                "/api/v1/prices/{commodity:" + COMMODITY + "}/{province}/history",
                                "/api/v1/prices/overview",
                                // #838: a READY product image (getProductImage) and the consent wording in force,
                                // readable before sign-in. The upper-case code keeps the caller's own ledger reads
                                // under /consents authenticated.
                                "/api/v1/product-images/{imageId:" + UUID + "}",
                                "/api/v1/consents/statements/{code:" + ENUM_CODE + "}").permitAll()
                        // #838 (D132): a legal representative without an account; rate limited per IP on its route.
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/public/organizations/representative-requests").permitAll()
                        // Coarse staff gate (gateway design 3.3, SRS v1.6): each action takes exactly its own staff
                        // role, no ADMIN fallback. Exact method+path matchers sit before the wildcards they narrow;
                        // the owning service still re-checks role and resource.
                        .pathMatchers(HttpMethod.GET, "/api/v1/admin/users", "/api/v1/admin/users/*").hasRole("OPERATOR")
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/admin/users/*/verify",
                                "/api/v1/admin/users/*/reject").hasRole("OPERATOR")
                        // #978 (#748): KYC document review takes OPERATOR; `*` matches one segment only, so these
                        // deeper paths would otherwise fall through to the ADMIN wildcard below.
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/admin/users/*/kyc-documents",
                                "/api/v1/admin/users/*/kyc-documents/*").hasRole("OPERATOR")
                        .pathMatchers("/api/v1/admin/users", "/api/v1/admin/users/**").hasRole("ADMIN")
                        // Breach review/resolve decides fault: ARBITRATOR only (OpenAPI x-roles, D14). An inspector
                        // only supplies findings, which reach attribution via the Level 1.5 report.
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/contracts/*/breach-cases/*/review",
                                "/api/v1/contracts/*/breach-cases/*/resolve").hasRole("ARBITRATOR")
                        // D84: the arbitration queue of breach cases is ARBITRATOR only (listBreachCasesForArbitration).
                        .pathMatchers(HttpMethod.GET, "/api/v1/arbitration/breach-cases").hasRole("ARBITRATOR")
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/contracts/*/milestones/*/force-majeure/resolve").hasRole("ARBITRATOR")
                        // D127 (#244): the force majeure queue is ARBITRATOR only; only the seller claims.
                        .pathMatchers(HttpMethod.GET, "/api/v1/arbitration/force-majeure").hasRole("ARBITRATOR")
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/contracts/*/milestones/*/force-majeure").hasRole("SELLER")
                        // #239: the failed milestone funding queue is OPERATOR only (listMilestoneFundingFailures).
                        .pathMatchers(HttpMethod.GET, "/api/v1/contracts/milestone-funding-failures").hasRole("OPERATOR")
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/contracts/*/activation/retry-deposit-lock",
                                "/api/v1/contracts/*/milestones/*/funding/retry",
                                // D93: re-dispatch the failed bank legs of a finalized remedy (retryRemedyLegs).
                                "/api/v1/contracts/*/remedy/retry-legs").hasRole("OPERATOR")
                        .pathMatchers(HttpMethod.POST, "/api/v1/contracts/*/termination/execute",
                                "/api/v1/contracts/*/termination/mutual/propose",
                                "/api/v1/contracts/*/termination/mutual/confirm",
                                "/api/v1/contracts/*/replacement/propose",
                                "/api/v1/contracts/*/replacement/confirm").hasAnyRole("BUYER", "SELLER")
                        // D125 (#240): only a party reports a breach (reportBreachCase).
                        .pathMatchers(HttpMethod.POST, "/api/v1/contracts/*/breach-cases").hasAnyRole("BUYER", "SELLER")
                        // #233: only a party withdraws an offer before the second signature.
                        .pathMatchers(HttpMethod.POST, "/api/v1/contracts/*/withdraw").hasAnyRole("BUYER", "SELLER")
                        // D42: the parties, not OPERATOR, stop a contract whose deposit lock failed.
                        .pathMatchers("/api/v1/contracts/*/activation/cancel",
                                "/api/v1/contracts/*/activation/cancel/**").hasAnyRole("BUYER", "SELLER")
                        .pathMatchers("/api/v1/admin/categories/**", "/api/v1/admin/products/**").hasRole("OPERATOR")
                        // D104 UC12: plot review queue, OPERATOR only (no ADMIN fallback).
                        .pathMatchers("/api/v1/admin/plot-reviews", "/api/v1/admin/plot-reviews/**").hasRole("OPERATOR")
                        .pathMatchers(HttpMethod.POST, "/api/v1/admin/reputation/actions/propose").hasRole("OPERATOR")
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/admin/reputation/actions/*/approve",
                                "/api/v1/admin/reputation/actions/*/reject").hasRole("ARBITRATOR")
                        .pathMatchers("/api/v1/admin/reputation/**").hasAnyRole("OPERATOR", "ARBITRATOR")
                        .pathMatchers(HttpMethod.POST, "/api/v1/inspections/*/milestones/*/reports",
                                "/api/v1/inspections/*/milestones/*/report-files").hasRole("INSPECTOR")
                        .pathMatchers("/api/v1/inspector/**").hasRole("INSPECTOR")
                        .pathMatchers("/api/v1/admin/inspections/**").hasRole("OPERATOR")
                        .pathMatchers(HttpMethod.POST, "/api/v1/prices/manual").hasRole("OPERATOR")
                        .pathMatchers("/api/v1/admin/prices/**").hasRole("OPERATOR")
                        // #943 (#905): file-service failure rows such as email_intake_failure, no ADMIN fallback.
                        .pathMatchers("/api/v1/admin/files", "/api/v1/admin/files/**").hasRole("OPERATOR")
                        // #838: staff read a CONTRACT conversation only under an open dispute (D151); conversation-
                        // service checks the dispute, the reason and writes the read-audit.
                        .pathMatchers("/api/v1/admin/conversations", "/api/v1/admin/conversations/**")
                                .hasAnyRole("OPERATOR", "ARBITRATOR")
                        // #838 (D132): organization reviews (maker-checker of two OPERATORs) and emergency suspension.
                        .pathMatchers("/api/v1/admin/organizations", "/api/v1/admin/organizations/**").hasRole("OPERATOR")
                        // #838 (D135): the queue of failed EUDR evidence packages and their regeneration.
                        .pathMatchers("/api/v1/admin/eudr", "/api/v1/admin/eudr/**").hasRole("OPERATOR")
                        .pathMatchers("/api/v1/analytics/**", "/api/v1/admin/analytics/**").hasRole("ADMIN")
                        .pathMatchers("/api/v1/admin/security/**", "/api/v1/admin/audit/**").hasRole("ADMIN")
                        // D97: a contract's evidence log for its parties only; staff read it under /admin/audit, no
                        // fallback here. audit-service checks the caller is the contract's BUYER or SELLER.
                        .pathMatchers("/api/v1/audit/**").hasAnyRole("BUYER", "SELLER")
                        .anyExchange().authenticated()
                )
                // #663: the gateway's own 401/403 are ErrorEnvelope JSON, not Spring Security's empty body
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(GatewayErrorResponses.authenticationEntryPoint())
                        .accessDeniedHandler(GatewayErrorResponses.accessDeniedHandler())
                )
                .oauth2ResourceServer(
                        oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                                // a rejected bearer token is answered here, not by exceptionHandling above
                                .authenticationEntryPoint(GatewayErrorResponses.authenticationEntryPoint())
                                .accessDeniedHandler(GatewayErrorResponses.accessDeniedHandler())
                                .bearerTokenConverter(exchange -> {
                                    String auth = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
                                    if (auth == null || !auth.startsWith("Bearer ")) {
                                        return Mono.empty();
                                    }
                                    return new ServerBearerTokenAuthenticationConverter().convert(exchange);
                                })
                )
                .build();
    }

    private static ReactiveJwtAuthenticationConverterAdapter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }

    private static Mono<Void> notFound(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
        return exchange.getResponse().setComplete();
    }
}
