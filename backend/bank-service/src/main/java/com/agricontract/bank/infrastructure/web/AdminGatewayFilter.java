package com.agricontract.bank.infrastructure.web;

import com.agricontract.web.error.ErrorEnvelope;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.RequestPath;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * /api/v1/admin/**: only a request the gateway forwarded (one X-Gateway-Secret equal to ours, compared in constant
 * time, and one X-User-Id UUID; 401 otherwise) for a user whose X-User-Role has ADMIN (403 otherwise). The dead
 * letters (#258) are open to OPERATOR too; DeadLetterController checks the role of each operation. No Spring Security,
 * like {@link InternalSecretFilter}.
 */
@Component
public class AdminGatewayFilter extends OncePerRequestFilter {

    private static final PathPattern ADMIN = PathPatternParser.defaultInstance.parse("/api/v1/admin/**");
    private static final PathPattern DEAD_LETTERS = PathPatternParser.defaultInstance.parse("/api/v1/admin/dlq/**");

    private final byte[] secret;
    private final ObjectMapper json;

    public AdminGatewayFilter(@Value("${gateway.internal-secret}") String secret, ObjectMapper json) {
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("GATEWAY_INTERNAL_SECRET must be set");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // The path as Spring MVC matches it, so an encoded or matrix form of the path is filtered too.
        return !matches(ADMIN, request);
    }

    private static boolean matches(PathPattern pattern, HttpServletRequest request) {
        return pattern.matches(RequestPath.parse(request.getRequestURI(), request.getContextPath())
                .pathWithinApplication());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String presented = single(request, "X-Gateway-Secret");
        String userId = single(request, "X-User-Id");
        String roles = single(request, "X-User-Role");
        if (presented == null || !MessageDigest.isEqual(presented.getBytes(StandardCharsets.UTF_8), secret)
                || !isUuid(userId) || roles == null) {
            refuse(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid gateway identity");
            return;
        }
        Set<String> roleSet = Arrays.stream(roles.split(",")).map(String::trim).collect(Collectors.toSet());
        boolean operatorAllowed = matches(DEAD_LETTERS, request);
        if (!roleSet.contains("ADMIN") && !(operatorAllowed && roleSet.contains("OPERATOR"))) {
            refuse(request, response, HttpStatus.FORBIDDEN, "FORBIDDEN",
                    operatorAllowed ? "OPERATOR or ADMIN only" : "ADMIN only");
            return;
        }
        chain.doFilter(new GatewayUserRequest(request, userId, roleSet), response);
    }

    private void refuse(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code,
                        String message) throws IOException {
        String correlation = request.getHeader("X-Correlation-Id");
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), new ErrorEnvelope(Instant.now(), status.value(),
                status.getReasonPhrase(), code, message, request.getRequestURI(),
                StringUtils.hasText(correlation) ? correlation : UUID.randomUUID().toString()));
    }

    private static String single(HttpServletRequest request, String name) {
        var values = Collections.list(request.getHeaders(name));
        return values.size() == 1 ? values.get(0) : null;
    }

    private static boolean isUuid(String value) {
        try {
            return value != null && UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
