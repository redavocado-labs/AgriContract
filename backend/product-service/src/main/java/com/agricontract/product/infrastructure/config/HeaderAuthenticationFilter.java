package com.agricontract.product.infrastructure.config;

import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

public class HeaderAuthenticationFilter extends OncePerRequestFilter {

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final List<String> IDENTITY_HEADERS = List.of("X-User-Id", "X-User-Role");
    private static final SimpleGrantedAuthority OPERATOR = new SimpleGrantedAuthority("ROLE_OPERATOR");
    private static final SimpleGrantedAuthority ARBITRATOR = new SimpleGrantedAuthority("ROLE_ARBITRATOR");

    private final String gatewaySecret;
    private final String serviceInternalSecret;

    public HeaderAuthenticationFilter(String gatewaySecret, String serviceInternalSecret) {
        this.gatewaySecret = gatewaySecret;
        this.serviceInternalSecret = serviceInternalSecret;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/actuator/health") || path.equals("/actuator/info");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        // #993: the same three checks as user-service's filter. A blank configured secret never matches, and a
        // repeated secret header is not a service call.
        String internalSecret = request.getHeader("X-Internal-Secret");
        if (serviceInternalSecret != null && !serviceInternalSecret.isBlank()
                && internalSecret != null && !hasMultipleValues(request, "X-Internal-Secret") && MessageDigest.isEqual(
                serviceInternalSecret.getBytes(StandardCharsets.UTF_8), internalSecret.getBytes(StandardCharsets.UTF_8))) {
            filterChain.doFilter(request, response);
            return;
        }

        // /internal/** is service identity only: a gateway-authenticated end user must never reach it.
        if (isInternalPath(request)) {
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Unauthorized");
            return;
        }

        String headerSecret = request.getHeader("X-Gateway-Secret");

        if (headerSecret == null || !MessageDigest.isEqual(
                headerSecret.getBytes(StandardCharsets.UTF_8), gatewaySecret.getBytes(StandardCharsets.UTF_8))) {
            writeError(request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Forbidden");
            return;
        }

        // A repeated identity header is ambiguous: getHeader() sees the first value while @RequestHeader joins all of them.
        if (IDENTITY_HEADERS.stream().anyMatch(name -> hasMultipleValues(request, name))) {
            writeError(request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Forbidden");
            return;
        }

        String userId = request.getHeader("X-User-Id");
        String userRole = request.getHeader("X-User-Role");

        if (userId != null && userRole != null) {
            List<SimpleGrantedAuthority> authorities = Arrays.stream(userRole.split(","))
                    .map(String::trim)
                    .filter(role -> !role.isEmpty())
                    .map(role -> new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)))
                    .collect(Collectors.toList());
            // A token carrying both OPERATOR and ARBITRATOR could propose and approve the same action (governance §5.2).
            if (authorities.contains(OPERATOR) && authorities.contains(ARBITRATOR)) {
                writeError(request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Forbidden");
                return;
            }
            var auth = new UsernamePasswordAuthenticationToken(userId, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(auth);
        }

        filterChain.doFilter(request, response);
    }

    // Rejected before any controller advice runs, so the shared ErrorEnvelope is written here (#424, D24).
    private static void writeError(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                                   String code, String message) throws IOException {
        String correlationId = request.getHeader(ErrorEnvelopeExceptionHandler.CORRELATION_HEADER);
        String traceId = correlationId == null || correlationId.isBlank()
                ? UUID.randomUUID().toString() : correlationId;
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        JSON.writeValue(response.getWriter(), new ErrorEnvelope(Instant.now(), status.value(),
                status.getReasonPhrase(), code, message, request.getRequestURI(), traceId));
    }

    private static boolean hasMultipleValues(HttpServletRequest request, String name) {
        Enumeration<String> values = request.getHeaders(name);
        if (values == null || !values.hasMoreElements()) {
            return false;
        }
        values.nextElement();
        return values.hasMoreElements();
    }

    // The Spring Security firewall has already rejected encoded slashes and dot segments, so the raw URI is safe to match.
    private static boolean isInternalPath(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals("/internal") || path.startsWith("/internal/");
    }
}
