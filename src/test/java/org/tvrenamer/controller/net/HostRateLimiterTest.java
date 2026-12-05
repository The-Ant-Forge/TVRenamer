package org.tvrenamer.controller.net;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

public class HostRateLimiterTest {

    private final FakeClock clock = new FakeClock();

    @Test
    void tvmazeBudgetIsTwentyPerTenSeconds() throws Exception {
        HostRateLimiter limiter = new HostRateLimiter(
            Map.of("api.tvmaze.com", SharedHttp.TVMAZE_LIMIT), null, clock);
        long start = clock.nowMillis();
        for (int i = 0; i < 20; i++) {
            limiter.acquire("api.tvmaze.com");
        }
        assertTrue(clock.sleeps.isEmpty(), "first 20 requests start at once");
        limiter.acquire("API.TVMAZE.COM");
        assertEquals(10_000L, clock.nowMillis() - start,
            "21st request waits until the first leaves the window");
    }

    @Test
    void reservationsQueueInOrder() {
        HostRateLimiter limiter = new HostRateLimiter(
            Map.of("h", new HostRateLimiter.Limit(2, 1_000L)), null, clock);
        assertEquals(0L, limiter.reserve("h"));
        assertEquals(0L, limiter.reserve("h"));
        // Without time passing, later callers get successive future slots.
        assertEquals(1_000L, limiter.reserve("h"));
        assertEquals(1_000L, limiter.reserve("h"));
        assertEquals(2_000L, limiter.reserve("h"));
    }

    @Test
    void hostsHaveSeparateBudgets() {
        HostRateLimiter limiter = new HostRateLimiter(
            Map.of("a", new HostRateLimiter.Limit(1, 1_000L)),
            new HostRateLimiter.Limit(1, 500L), clock);
        assertEquals(0L, limiter.reserve("a"));
        assertEquals(0L, limiter.reserve("b"));
        assertEquals(1_000L, limiter.reserve("a"));
        assertEquals(500L, limiter.reserve("b"));
    }

    @Test
    void noDefaultMeansUnlimited() {
        HostRateLimiter limiter = new HostRateLimiter(Map.of(), null, clock);
        for (int i = 0; i < 100; i++) {
            assertEquals(0L, limiter.reserve("anywhere"));
        }
    }

    @Test
    void budgetRefillsAsTimePasses() {
        HostRateLimiter limiter = new HostRateLimiter(
            Map.of("h", new HostRateLimiter.Limit(2, 1_000L)), null, clock);
        limiter.reserve("h");
        limiter.reserve("h");
        clock.now += 1_000L;
        assertEquals(0L, limiter.reserve("h"));
    }
}
