package com.agricontract.audit.infrastructure.web;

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
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * /api/** (D97 evidence log): only requests the gateway forwarded, carrying exactly one X-Gateway-Secret equal to
 * ours (constant-time), one X-User-Id UUID and one X-User-Role list of known roles. The identity goes to the request
 * attribute {@link #VIEWER}; anything else is 401 with the shared ErrorEnvelope. No Spring Security, as bank-service.
 */
@Component
public class GatewayIdentityFilter extends OncePerRequestFilter {

    public static final String VIEWER = "auditViewer";
    private static final PathPattern API = PathPatternParser.defaultInstance.parse("/api/**");
    /** security: [] operations (getDocumentSigningCertificate): no caller identity to check. */
    private static final PathPattern PUBLIC = PathPatternParser.defaultInstance.parse("/api/v1/public/**");
    private static final PathPattern EXTERNAL_VERIFIER = PathPatternParser.defaultInstance.parse(AuditHashController.PATH);
    private static final Set<String> ROLES = Set.of("BUYER", "SELLER", "INSPECTOR", "OPERATOR", "ARBITRATOR", "ADMIN");
    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final byte[] secret;
    private final ObjectMapper json;

    public GatewayIdentityFilter(@Value("${gateway.internal-secret}") String secret, ObjectMapper json) {
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("GATEWAY_INTERNAL_SECRET must be set");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.json = json;
    }

    /** Who is reading: the user id and roles the gateway took from the token. */
    public record Viewer(String userId, Set<String> roles) {
        public boolean has(String role) {
            return roles.contains(role);
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var path = RequestPath.parse(request.getRequestURI(), request.getContextPath()).pathWithinApplication();
        return !API.matches(path) || EXTERNAL_VERIFIER.matches(path) || PUBLIC.matches(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String supplied = single(request, "X-Gateway-Secret");
        String userId = single(request, "X-User-Id");
        String roles = single(request, "X-User-Role");
        if (supplied != null && MessageDigest.isEqual(secret, supplied.getBytes(StandardCharsets.UTF_8))
                && userId != null && UUID_TEXT.matcher(userId).matches() && roles != null) {
            Set<String> roleSet = Arrays.stream(roles.split(",", -1)).map(String::trim).collect(Collectors.toSet());
            if (!roleSet.isEmpty() && ROLES.containsAll(roleSet)) {
                Viewer viewer = new Viewer(userId.toLowerCase(), Set.copyOf(roleSet));
                request.setAttribute(VIEWER, viewer);
                chain.doFilter(new GatewayUserRequest(request, viewer.userId(), viewer.roles()), response);
                return;
            }
        }
        reject(request, response, json, "Missing or invalid gateway identity");
    }

    static void reject(HttpServletRequest request, HttpServletResponse response, ObjectMapper json, String message)
            throws IOException {
        String correlation = request.getHeader("X-Correlation-Id");
        HttpStatus status = HttpStatus.UNAUTHORIZED;
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), new ErrorEnvelope(Instant.now(), status.value(),
                status.getReasonPhrase(), "UNAUTHORIZED", message, request.getRequestURI(),
                StringUtils.hasText(correlation) ? correlation : UUID.randomUUID().toString()));
    }

    static String single(HttpServletRequest request, String name) {
        var values = Collections.list(request.getHeaders(name));
        return values.size() == 1 ? values.getFirst() : null;
    }
}
