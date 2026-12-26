package com.agricontract.inspection.infrastructure.security;

import com.agricontract.web.error.ErrorEnvelope;
import com.agricontract.web.error.ErrorEnvelopeExceptionHandler;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;

final class AuthenticationErrorResponse {
    private static final JsonMapper JSON = JsonMapper.builder().addModule(new JavaTimeModule()).build();
    private AuthenticationErrorResponse() { }

    static void unauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, 401, "Unauthorized", "UNAUTHORIZED");
    }

    static void forbidden(HttpServletRequest request, HttpServletResponse response) throws IOException {
        write(request, response, 403, "Forbidden", "FORBIDDEN");
    }

    private static void write(HttpServletRequest request, HttpServletResponse response, int status,
            String error, String code) throws IOException {
        String trace = request.getHeader(ErrorEnvelopeExceptionHandler.CORRELATION_HEADER);
        if (!StringUtils.hasText(trace)) trace = UUID.randomUUID().toString();
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        JSON.writeValue(response.getOutputStream(), new ErrorEnvelope(Instant.now(), status, error,
                code, error, request.getRequestURI(), trace));
    }
}
