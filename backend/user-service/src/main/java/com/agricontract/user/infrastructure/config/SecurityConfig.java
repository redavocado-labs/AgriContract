package com.agricontract.user.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
    @Value("${gateway.internal-secret}")
    private String gatewaySecret;

    @Value("${service.internal-secret}")
    private String serviceInternalSecret;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new HeaderAuthenticationFilter(gatewaySecret, serviceInternalSecret),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        // Exactly one staff role per function, no ADMIN fallback (governance §5.2/§5.4).
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users").hasRole("OPERATOR")
                        // KYC documents of a profile: audited reads (#748, #155)
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users/*/kyc-documents",
                                "/api/v1/admin/users/*/kyc-documents/*").hasRole("OPERATOR")
                        // Full KYC profile: an audited read (#155)
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users/*").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/admin/users/*/verify", "/api/v1/admin/users/*/reject").hasRole("OPERATOR")
                        // Staff accounts (design §13, D141): ADMIN creates, locks and unlocks.
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/staff", "/api/v1/admin/staff/*/lock",
                                "/api/v1/admin/staff/*/unlock").hasRole("ADMIN")
                        // D141: OPERATOR enters the INSPECTOR licence expiry after checking the licence.
                        .requestMatchers(HttpMethod.PUT, "/api/v1/admin/staff/*/inspector-licence").hasRole("OPERATOR")
                        // searchAccounts (contract x-roles)
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/accounts")
                        .hasAnyRole("ADMIN", "OPERATOR", "ARBITRATOR")
                        // Organization review queue, maker and checker steps (#836, design §10.4/§10.6)
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/organizations/reviews",
                                "/api/v1/admin/organizations/reviews/*").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/organizations/reviews/*/documents/*")
                                .hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/organizations/reviews/*/proposal",
                                "/api/v1/admin/organizations/reviews/*/approval",
                                "/api/v1/admin/organizations/*/members/*/emergency-suspension").hasRole("OPERATOR")
                        // Audit reads (#911): the role change log and who opened which KYC record
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/role-changes", "/api/v1/admin/kyc-reads")
                                .hasRole("ADMIN")
                        // Dead letters (#1086): DeadLetterController checks the exact role of each operation
                        .requestMatchers("/api/v1/admin/dlq/user/**").hasAnyRole("OPERATOR", "ADMIN")
                        // Account recovery by papers (#876, design §14): the OPERATOR queue, audited reads and decision
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/account-recovery/requests",
                                "/api/v1/admin/account-recovery/requests/*",
                                "/api/v1/admin/account-recovery/requests/*/documents/*").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/account-recovery/requests/*/decision")
                                .hasRole("OPERATOR")
                        .requestMatchers("/api/v1/admin/**").denyAll()
                        // Organization applications and the caller's own organization (#836)
                        .requestMatchers(HttpMethod.POST, "/api/v1/organizations/applications",
                                "/api/v1/organizations/bank-account-lookup",
                                "/api/v1/organizations/applications/*/documents",
                                "/api/v1/organizations/me/representative-changes").hasAnyRole("BUYER", "SELLER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/organizations/applications/mine",
                                "/api/v1/organizations/me").hasAnyRole("BUYER", "SELLER")
                        // Members, invitations and authorization letters; the use cases check the permission (#837)
                        .requestMatchers(HttpMethod.GET, "/api/v1/organizations/me/members",
                                "/api/v1/organizations/me/authorizations", "/api/v1/organizations/me/invitations",
                                "/api/v1/organizations/invitations/received").hasAnyRole("BUYER", "SELLER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/organizations/me/members/*/authorization/revoke",
                                "/api/v1/organizations/me/authorizations", "/api/v1/organizations/me/invitations",
                                "/api/v1/organizations/invitations/*/accept", "/api/v1/organizations/me/leave",
                                "/api/v1/organizations/invitations/*/decline").hasAnyRole("BUYER", "SELLER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/organizations/me/members/*/trade-permission")
                                .hasAnyRole("BUYER", "SELLER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/organizations/me/members/*",
                                "/api/v1/organizations/me/invitations/*").hasAnyRole("BUYER", "SELLER")
                        // Counterparty page (getPublicOrganization)
                        .requestMatchers(HttpMethod.GET, "/api/v1/organizations/*")
                                .hasAnyRole("BUYER", "SELLER", "OPERATOR", "ARBITRATOR")
                        .requestMatchers("/api/v1/organizations/**").denyAll()
                        // A legal representative without an account (design §10.5); rate limited at the gateway
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/organizations/representative-requests")
                                .permitAll()
                        // Account recovery without a login (#876, design §14); rate limited at the gateway
                        .requestMatchers(HttpMethod.POST, "/api/v1/public/account-recovery/**").permitAll()
                        // Consent ledger (#851, D136): the wording is public, the ledger is a trading account's own
                        .requestMatchers(HttpMethod.GET, "/api/v1/consents/statements/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/consents", "/api/v1/consents/history")
                                .hasAnyRole("BUYER", "SELLER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/consents").hasAnyRole("BUYER", "SELLER")
                        .requestMatchers("/api/v1/consents/**").denyAll()
                        // D141: only self-registered accounts verify a phone; staff accounts have none (§13).
                        .requestMatchers(HttpMethod.POST, "/api/v1/users/me/phone-verification",
                                "/api/v1/users/me/phone-verification/confirm").hasAnyRole("BUYER", "SELLER")
                        // The caller's own KYC documents and resubmission, every method (#748)
                        .requestMatchers("/api/v1/users/me/kyc-documents", "/api/v1/users/me/kyc-documents/*",
                                "/api/v1/users/me/kyc/resubmit").hasAnyRole("BUYER", "SELLER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/me/eligibility").hasAnyRole("BUYER", "SELLER")
                        // requestProfileChange; the use case checks who may ask (D177, #884)
                        .requestMatchers(HttpMethod.POST, "/api/v1/users/me/profile-change")
                                .hasAnyRole("BUYER", "SELLER")
                        // updateMyProfile acts on the principal's own profile (#911)
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/users/me").authenticated()
                        // Profile reads need an end-user principal (design §4.1): /me is the owner's own profile, and
                        // the public DTO is for logged-in users. Service-to-service reads go to /internal/v1/users/{userId}.
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/**").authenticated()
                        // Email verification acts on the principal's own profile (design §4.4).
                        .requestMatchers(HttpMethod.POST, "/api/v1/users/me/**").authenticated()
                        .anyRequest().permitAll()
                )
                .exceptionHandling(ex -> ex
                        // No principal is an authentication failure (401); a principal without the role is 403.
                        .authenticationEntryPoint((request, response, e) -> HeaderAuthenticationFilter.writeUnauthorized(request, response))
                        .accessDeniedHandler((request, response, e) -> HeaderAuthenticationFilter.writeForbidden(request, response))
                )
                .build();
    }
}
