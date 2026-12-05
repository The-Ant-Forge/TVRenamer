package org.tvrenamer.controller.net;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

/**
 * Minimal HTTP seam used by every provider client (TVMaze, TheTVDB v4, TMDB,
 * OMDb), so auth, retry and parsing are testable offline. The shared policy
 * (rate limit, retries) lives in {@code controller.net.RetryingTransport}.
 */
public interface HttpTransport {

    /**
     * HTTP result: status code, raw response body (may be empty) and response
     * headers keyed by lower-case name (first value only).
     */
    record TransportResponse(int status, String body, Map<String, String> headers) {

        public TransportResponse {
            headers = (headers == null) ? Map.of() : Map.copyOf(headers);
        }

        public TransportResponse(int status, String body) {
            this(status, body, Map.of());
        }

        /** @return the named header's value, or null; the name is case-insensitive */
        public String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }

    TransportResponse post(String url, String jsonBody, Map<String, String> headers)
        throws IOException;

    TransportResponse get(String url, Map<String, String> headers) throws IOException;
}
