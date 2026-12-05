package org.tvrenamer.controller.net;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.logging.Logger;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;

/**
 * The shared HTTP policy for every provider client (TVMaze, TheTVDB v4,
 * TMDB, OMDb): wraps a raw transport with a per-host rate limit and bounded
 * retries.
 *
 * <ul>
 *   <li>Each attempt first waits for a slot from the {@link HostRateLimiter}.</li>
 *   <li>HTTP 429 and 5xx responses and transport {@link IOException}s are
 *       retried up to {@link RetryPolicy#maxAttempts()} tries in all.</li>
 *   <li>The wait before a retry is the server's {@code Retry-After} (seconds
 *       or an HTTP date) when given, else an exponential backoff. A
 *       Retry-After longer than the policy allows ends the retries.</li>
 *   <li>Other statuses (including 401 and 404) are returned at once: they are
 *       answers, not transient failures.</li>
 * </ul>
 *
 * <p>When retries run out, the last response is returned (or the last
 * IOException thrown); the client turns it into a transient failure.
 */
public final class RetryingTransport implements TvdbV4Transport {

    private static final Logger logger = Logger.getLogger(RetryingTransport.class.getName());

    /** One request, as a retryable action. */
    @FunctionalInterface
    private interface Call {
        TvdbHttpResponse send() throws IOException;
    }

    private final TvdbV4Transport delegate;
    private final RetryPolicy policy;
    private final HostRateLimiter limiter;
    private final HttpClock clock;

    /**
     * @param delegate the transport that performs single requests
     * @param policy retry policy
     * @param limiter per-host rate limiter, or null for none
     * @param clock time source and sleeper
     */
    public RetryingTransport(TvdbV4Transport delegate, RetryPolicy policy,
                             HostRateLimiter limiter, HttpClock clock) {
        this.delegate = delegate;
        this.policy = policy;
        this.limiter = limiter;
        this.clock = clock;
    }

    @Override
    public TvdbHttpResponse post(String url, String jsonBody, Map<String, String> headers)
        throws IOException {
        return execute(url, () -> delegate.post(url, jsonBody, headers));
    }

    @Override
    public TvdbHttpResponse get(String url, Map<String, String> headers) throws IOException {
        return execute(url, () -> delegate.get(url, headers));
    }

    private TvdbHttpResponse execute(String url, Call call) throws IOException {
        String host = hostOf(url);
        for (int attempt = 1; ; attempt++) {
            boolean last = attempt >= policy.maxAttempts();
            long delay;
            try {
                if (limiter != null) {
                    limiter.acquire(host);
                }
                TvdbHttpResponse resp = call.send();
                if (last || !HttpErrors.isRetryable(resp.status())) {
                    return resp;
                }
                Long retryAfter = retryAfterMillis(resp.header("Retry-After"));
                if (retryAfter != null && retryAfter > policy.maxRetryAfterMillis()) {
                    // The server asks for a longer pause than a lookup should
                    // hang for: report the failure now.
                    return resp;
                }
                delay = (retryAfter != null) ? retryAfter : policy.backoffMillis(attempt);
                logger.fine("HTTP " + resp.status() + " from " + host + "; retry "
                    + attempt + " in " + delay + " ms");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("interrupted waiting for " + host);
            } catch (IOException e) {
                if (last || e instanceof InterruptedIOException
                    || Thread.currentThread().isInterrupted()) {
                    throw e;
                }
                delay = policy.backoffMillis(attempt);
                logger.fine("request to " + host + " failed (" + e.getMessage()
                    + "); retry " + attempt + " in " + delay + " ms");
            }
            try {
                clock.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("interrupted waiting to retry " + host);
            }
        }
    }

    /**
     * Parse a Retry-After value: delay-seconds or an HTTP date.
     *
     * @return the delay in milliseconds (never negative), or null if absent or unreadable
     */
    Long retryAfterMillis(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        try {
            long seconds = Long.parseLong(v);
            return (seconds < 0) ? null : Math.multiplyExact(seconds, 1000L);
        } catch (NumberFormatException | ArithmeticException e) {
            // not delay-seconds; try an HTTP date
        }
        try {
            long at = ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli();
            return Math.max(0L, at - clock.wallMillis());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Host of a URL, for rate limiting; never logged with its query (it may hold a key). */
    static String hostOf(String url) {
        try {
            String host = URI.create(url).getHost();
            return (host == null) ? "" : host;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
