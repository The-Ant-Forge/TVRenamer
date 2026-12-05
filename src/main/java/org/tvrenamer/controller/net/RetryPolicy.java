package org.tvrenamer.controller.net;

/**
 * When and how long {@link RetryingTransport} waits before trying a request
 * again.
 *
 * @param maxAttempts total tries, including the first (at least 1)
 * @param baseBackoffMillis wait before the first retry when the server gives
 *     no Retry-After; doubles for each further retry
 * @param maxRetryAfterMillis longest Retry-After the transport will wait out;
 *     a longer one ends the retries and returns the response as it is
 */
public record RetryPolicy(int maxAttempts, long baseBackoffMillis, long maxRetryAfterMillis) {

    /** Three tries, waiting 1 s then 2 s, honouring Retry-After up to 30 s. */
    public static final RetryPolicy DEFAULT = new RetryPolicy(3, 1000L, 30_000L);

    public RetryPolicy {
        if (maxAttempts < 1 || baseBackoffMillis < 0 || maxRetryAfterMillis < 0) {
            throw new IllegalArgumentException("invalid retry policy");
        }
    }

    /**
     * @param failedAttempt the attempt that just failed, counting from 1
     * @return the backoff before the next attempt
     */
    public long backoffMillis(int failedAttempt) {
        int shift = Math.min(Math.max(failedAttempt - 1, 0), 16);
        return baseBackoffMillis << shift;
    }
}
