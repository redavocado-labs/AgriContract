package com.agricontract.gateway.filter;

import com.agricontract.gateway.infrastructure.security.GatewayIdentity;
import com.agricontract.gateway.infrastructure.security.RejectedTokenException;
import com.agricontract.gateway.infrastructure.security.WebSocketTicketAuthentication;
import com.agricontract.gateway.infrastructure.web.GatewayErrorResponses;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;

/**
 * Strips client-supplied identity headers from every routed request and re-injects identity from the
 * verified JWT, or from the websocket ticket that stands in for it (gateway design 2.1). Which paths require a
 * JWT is decided by SecurityConfig: a request reaching this filter without a principal is on a public route and is
 * forwarded without X-User-* headers.
 *
 * <p>It runs at {@link #ORDER}, ahead of every routing filter. Left at the default lowest precedence it would run
 * after WebsocketRoutingFilter (lowest - 1), so a websocket upgrade would reach the service with the client's own
 * X-User-* headers and no gateway secret (#838).
 */
@Component
public class UserContextInjectionFilter implements GlobalFilter, Ordered {
    /** Before the route filters and every routing filter (NettyRoutingFilter, WebsocketRoutingFilter). */
    public static final int ORDER = 0;
    static final String AUTH_TIME_HEADER = "X-User-Auth-Time";

    @Value("${gateway.internal-secret}")
    private String internalSecret;

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();

        return exchange.getPrincipal()
                .flatMap(principal -> {
                    if (principal instanceof JwtAuthenticationToken jwtAuth) {
                        return Mono.just(GatewayIdentity.of(jwtAuth));
                    }
                    // A websocket handshake carries the identity of the JWT its ticket was issued for (D160).
                    if (principal instanceof WebSocketTicketAuthentication ticketAuth) {
                        return Mono.just(ticketAuth.identity());
                    }
                    return Mono.<GatewayIdentity>empty();
                })
                .map(identity -> (ServerHttpRequest) new UserContextRequestDecorator(request, identity.userId(),
                        identity.roles(), identity.authTime(), internalSecret))
                .defaultIfEmpty(new UserContextRequestDecorator(request, null, null, null, internalSecret))
                .flatMap(decorated -> chain.filter(exchange.mutate().request(decorated).build()))
                // #993: the same ErrorEnvelope as the security chain's own 401/403, not Spring's default error JSON
                .onErrorResume(RejectedTokenException.class, rejected ->
                        GatewayErrorResponses.write(exchange, rejected.status(), rejected.code(),
                                rejected.getMessage()));
    }

    /**
     * Original request's HttpHeaders is read-only by contract (AbstractServerHttpRequest
     * wraps it via HttpHeaders.readOnlyHttpHeaders). Building a brand-new HttpHeaders here
     * (instead of relying on ServerHttpRequest.Builder#header(...)) sidesteps that entirely.
     */
    private static class UserContextRequestDecorator extends ServerHttpRequestDecorator {

        private final HttpHeaders headers;

        UserContextRequestDecorator(ServerHttpRequest delegate, String userId, String roles, String authTime,
                                     String gatewaySecret) {
            super(delegate);
            HttpHeaders copy = new HttpHeaders();
            copy.addAll(delegate.getHeaders());
            copy.remove(HttpHeaders.AUTHORIZATION);
            copy.remove("X-Internal-Secret");
            List<String> forgedUserHeaders = copy.keySet().stream()
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith("x-user-"))
                    .toList();
            forgedUserHeaders.forEach(copy::remove);
            if (userId != null) {
                copy.set("X-User-Id", userId);
                copy.set("X-User-Role", roles);
                if (authTime != null) {
                    copy.set(AUTH_TIME_HEADER, authTime);
                }
            }
            copy.set("X-Gateway-Secret", gatewaySecret);
            this.headers = HttpHeaders.readOnlyHttpHeaders(copy);
        }

        @Override
        public HttpHeaders getHeaders() {
            return this.headers;
        }
    }
}
