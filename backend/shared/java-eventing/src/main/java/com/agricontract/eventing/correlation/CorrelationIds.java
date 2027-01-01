package com.agricontract.eventing.correlation;

import org.slf4j.MDC;

import java.net.http.HttpRequest;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The id of the request or message this thread is handling, kept in the logging MDC (#530, D185). It is for finding
 * log lines only: a client may send its own, so it is never evidence and never a deduplication key.
 *
 * <p>The MDC belongs to one thread. Code that hands work to another thread must open the id there itself;
 * LayerRules refuses such code in the services so it cannot happen unnoticed.
 */
public final class CorrelationIds {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    // Canonical 8-4-4-4-12 form, as the gateway checks it. Nothing else may reach the logs (D61).
    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    /** Puts back what the thread had before, also when that was nothing. */
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    private CorrelationIds() {
    }

    public static boolean isValid(String id) {
        return id != null && UUID_TEXT.matcher(id).matches();
    }

    /** Empty outside a request or message, e.g. in a scheduled job. */
    public static Optional<String> current() {
        return Optional.ofNullable(MDC.get(MDC_KEY));
    }

    /** Use in try-with-resources. An id that is not a UUID clears the MDC instead, so no older id is logged. */
    public static Scope open(String id) {
        String previous = MDC.get(MDC_KEY);
        set(isValid(id) ? id : null);
        return () -> set(previous);
    }

    /** For java.net.http clients; Feign and RestClient.Builder beans get the header from the auto-configuration. */
    public static HttpRequest.Builder forward(HttpRequest.Builder request) {
        current().ifPresent(id -> request.setHeader(HEADER, id));
        return request;
    }

    private static void set(String id) {
        if (id == null) {
            MDC.remove(MDC_KEY);
        } else {
            MDC.put(MDC_KEY, id);
        }
    }
}
