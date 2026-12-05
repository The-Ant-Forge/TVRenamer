package org.tvrenamer.controller.net;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Per-host sliding-window rate limiter: at most {@code maxRequests} requests
 * may start within any {@code windowMillis} window for one host. Callers over
 * the limit wait for the next free slot.
 *
 * <p>Slots are reserved under a lock and waited for outside it, so concurrent
 * callers queue up in order instead of all waking at the same moment.
 */
public final class HostRateLimiter {

    /** A request budget: {@code maxRequests} per {@code windowMillis}. */
    public record Limit(int maxRequests, long windowMillis) {
        public Limit {
            if (maxRequests <= 0 || windowMillis <= 0) {
                throw new IllegalArgumentException("limit must be positive");
            }
        }
    }

    private final Map<String, Limit> limits;
    private final Limit defaultLimit;
    private final HttpClock clock;
    private final Map<String, Deque<Long>> slots = new HashMap<>();

    /**
     * @param limits per-host limits, keyed by lower-case host name
     * @param defaultLimit limit for other hosts, or null for no limit
     * @param clock time source and sleeper
     */
    public HostRateLimiter(Map<String, Limit> limits, Limit defaultLimit, HttpClock clock) {
        Map<String, Limit> copy = new HashMap<>();
        limits.forEach((host, limit) -> copy.put(host.toLowerCase(Locale.ROOT), limit));
        this.limits = copy;
        this.defaultLimit = defaultLimit;
        this.clock = clock;
    }

    /**
     * Wait until a request to the host may start, and claim that slot.
     *
     * @param host the request's host name; null or unknown hosts use the default
     * @throws InterruptedException if interrupted while waiting
     */
    public void acquire(String host) throws InterruptedException {
        long wait = reserve(host);
        if (wait > 0) {
            clock.sleep(wait);
        }
    }

    /** Claim the next free slot for the host; return how long to wait for it. */
    synchronized long reserve(String host) {
        String key = (host == null) ? "" : host.toLowerCase(Locale.ROOT);
        Limit limit = limits.getOrDefault(key, defaultLimit);
        if (limit == null) {
            return 0L;
        }
        long now = clock.nowMillis();
        // The last maxRequests slots, oldest first (start times never decrease).
        Deque<Long> taken = slots.computeIfAbsent(key, k -> new ArrayDeque<>());
        long start = now;
        if (taken.size() >= limit.maxRequests()) {
            // The request maxRequests back must be a full window behind this one.
            start = Math.max(now, taken.peekFirst() + limit.windowMillis());
            taken.pollFirst();
        }
        taken.addLast(start);
        return start - now;
    }
}
