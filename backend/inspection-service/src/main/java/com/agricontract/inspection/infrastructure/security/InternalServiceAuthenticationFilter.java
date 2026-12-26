package com.agricontract.inspection.infrastructure.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.List;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import org.springframework.web.filter.OncePerRequestFilter;

/** Authenticate the internal lookup before request binding; gateway credentials grant no access. */
public final class InternalServiceAuthenticationFilter extends OncePerRequestFilter {
    private final byte[] secret;
    public InternalServiceAuthenticationFilter(String secret) {
        if (secret == null || secret.isBlank()) throw new IllegalArgumentException("Internal service secret required");
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        var values = Collections.list(request.getHeaders("X-Internal-Secret"));
        if (values.size() != 1 || !MessageDigest.isEqual(secret, values.getFirst().getBytes(StandardCharsets.UTF_8))) {
            AuthenticationErrorResponse.unauthorized(request, response);
            return;
        }
        var previous = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                "internal-service", null, List.of(new SimpleGrantedAuthority("ROLE_INTERNAL_LEVEL2_LOOKUP"))));
        SecurityContextHolder.setContext(context);
        try { chain.doFilter(request, response); }
        finally { SecurityContextHolder.setContext(previous); }
    }
}
