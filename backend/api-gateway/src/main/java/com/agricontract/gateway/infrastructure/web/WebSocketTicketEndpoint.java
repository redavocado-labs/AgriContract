package com.agricontract.gateway.infrastructure.web;

import com.agricontract.gateway.infrastructure.security.GatewayIdentity;
import com.agricontract.gateway.infrastructure.security.RejectedTokenException;
import com.agricontract.gateway.infrastructure.security.WebSocketTicketStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

import java.util.Map;

import static org.springframework.web.reactive.function.server.RequestPredicates.POST;

/**
 * issueWebSocketTicket (supplementary-services-api.yaml, x-owner api-gateway, D160): the gateway answers
 * POST /api/v1/ws-tickets itself and no backend service is called. SecurityConfig requires a Bearer JWT here like on
 * every authenticated route, and the denylist has already refused a locked staff token (design 2.2).
 */
@Configuration
public class WebSocketTicketEndpoint {

    public static final String PATH = "/api/v1/ws-tickets";

    @Bean
    public RouterFunction<ServerResponse> webSocketTicketRoute(WebSocketTicketStore tickets) {
        return RouterFunctions.route(POST(PATH), request -> request.principal()
                .cast(JwtAuthenticationToken.class)
                .map(GatewayIdentity::of)
                .map(tickets::issue)
                .flatMap(issued -> ServerResponse.status(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(Map.of(
                                "ticket", issued.ticket(),
                                "expiresAt", issued.expiresAt().toString())))
                // #993: the same ErrorEnvelope as on every routed path
                .onErrorResume(RejectedTokenException.class, rejected -> ServerResponse.status(rejected.status())
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(GatewayErrorResponses.envelope(request.exchange(), rejected.status(),
                                rejected.code(), rejected.getMessage()))));
    }
}
