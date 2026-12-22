package com.agricontract.gateway.infrastructure.web;

import com.agricontract.gateway.filter.CorrelationIdFilter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The gateway's own 401 and 403 as the contract's ErrorEnvelope (golden-flow-api.yaml components.responses
 * Unauthorized/Forbidden, #663) instead of Spring Security's empty body. traceId is the request's X-Correlation-Id,
 * which CorrelationIdFilter set before security ran, so the body and the response header carry the same id.
 */
public final class GatewayErrorResponses {

    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String FORBIDDEN = "FORBIDDEN";

    private static final ObjectMapper JSON = new ObjectMapper();

    private GatewayErrorResponses() {
    }

    /** Missing token, or a token that is malformed, badly signed, expired or for another issuer/audience. */
    public static ServerAuthenticationEntryPoint authenticationEntryPoint() {
        return (exchange, ex) -> {
            // RFC 6750: a rejected token says so, a missing one only names the scheme
            exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE,
                    rejectedToken(ex) ? "Bearer error=\"invalid_token\"" : "Bearer");
            return write(exchange, HttpStatus.UNAUTHORIZED, UNAUTHORIZED, rejectedToken(ex)
                    ? "The access token is invalid or expired"
                    : "Authentication is required");
        };
    }

    /** An authenticated caller whose roles do not allow the route (gateway design 3.3, no fallback role). */
    public static ServerAccessDeniedHandler accessDeniedHandler() {
        return (exchange, ex) -> write(exchange, HttpStatus.FORBIDDEN, FORBIDDEN,
                "Your role is not allowed to perform this action");
    }

    public static Mono<Void> write(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.empty();
        }
        Map<String, Object> body = envelope(exchange, status, code, message);
        byte[] bytes;
        try {
            bytes = JSON.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            bytes = ("{\"code\":\"" + code + "\"}").getBytes(StandardCharsets.UTF_8);
        }
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().setContentLength(bytes.length);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    /** The ErrorEnvelope body, for a caller that writes its own response. */
    public static Map<String, Object> envelope(ServerWebExchange exchange, HttpStatus status, String code,
                                               String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("code", code);
        body.put("message", message);
        body.put("path", exchange.getRequest().getPath().value());
        String traceId = exchange.getRequest().getHeaders().getFirst(CorrelationIdFilter.HEADER);
        body.put("traceId", traceId != null ? traceId : "");
        return body;
    }

    private static boolean rejectedToken(AuthenticationException ex) {
        // InvalidBearerTokenException and the JWT validation failures are all OAuth2AuthenticationException
        return ex instanceof OAuth2AuthenticationException;
    }
}
