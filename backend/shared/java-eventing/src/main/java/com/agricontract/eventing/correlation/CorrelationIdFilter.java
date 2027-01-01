package com.agricontract.eventing.correlation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the request's X-Correlation-Id in the MDC while it is handled. A request without a valid one (an internal call
 * that did not forward it) gets a new id, and the rest of the service sees that id as the header, so the traceId of an
 * error answer is the id in the log.
 */
public class CorrelationIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(CorrelationIds.HEADER);
        boolean valid = CorrelationIds.isValid(incoming);
        String id = valid ? incoming : UUID.randomUUID().toString();
        try (CorrelationIds.Scope ignored = CorrelationIds.open(id)) {
            chain.doFilter(valid ? request : new WithCorrelationId(request, id), response);
        }
    }

    private static final class WithCorrelationId extends HttpServletRequestWrapper {
        private final String id;

        private WithCorrelationId(HttpServletRequest request, String id) {
            super(request);
            this.id = id;
        }

        @Override
        public String getHeader(String name) {
            return CorrelationIds.HEADER.equalsIgnoreCase(name) ? id : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return CorrelationIds.HEADER.equalsIgnoreCase(name)
                    ? Collections.enumeration(Set.of(id)) : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            Set<String> names = new LinkedHashSet<>(Collections.list(super.getHeaderNames()));
            names.removeIf(CorrelationIds.HEADER::equalsIgnoreCase);
            names.add(CorrelationIds.HEADER);
            return Collections.enumeration(names);
        }
    }
}
