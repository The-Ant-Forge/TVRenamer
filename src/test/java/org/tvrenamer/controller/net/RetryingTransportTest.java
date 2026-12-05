package org.tvrenamer.controller.net;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport.TvdbHttpResponse;

/**
 * Pins the shared HTTP retry policy (Code Review Round 5 #10): three tries,
 * retry only 429/5xx/IOException, honour Retry-After, exponential backoff.
 * Runs on a fake clock, so nothing sleeps for real.
 */
public class RetryingTransportTest {

    /** Scripted transport: each step is a response or an IOException to throw. */
    static final class Script implements TvdbV4Transport {
        final List<Object> steps = new ArrayList<>();
        final List<String> urls = new ArrayList<>();

        Script then(int status) {
            steps.add(new TvdbHttpResponse(status, "body" + status));
            return this;
        }

        Script then(int status, String retryAfter) {
            steps.add(new TvdbHttpResponse(status, "", Map.of("retry-after", retryAfter)));
            return this;
        }

        Script thenThrow(IOException e) {
            steps.add(e);
            return this;
        }

        private TvdbHttpResponse next(String url) throws IOException {
            urls.add(url);
            Object step = steps.remove(0);
            if (step instanceof IOException e) {
                throw e;
            }
            return (TvdbHttpResponse) step;
        }

        @Override
        public TvdbHttpResponse post(String url, String body, Map<String, String> h)
            throws IOException {
            return next(url);
        }

        @Override
        public TvdbHttpResponse get(String url, Map<String, String> h) throws IOException {
            return next(url);
        }
    }

    private final FakeClock clock = new FakeClock();

    private RetryingTransport transport(Script script) {
        return new RetryingTransport(script, RetryPolicy.DEFAULT, null, clock);
    }

    private static final String URL = "https://api.tvmaze.com/shows/1";

    @Test
    void successIsReturnedWithoutRetry() throws Exception {
        Script s = new Script().then(200);
        assertEquals(200, transport(s).get(URL, Map.of()).status());
        assertEquals(1, s.urls.size());
        assertTrue(clock.sleeps.isEmpty());
    }

    @Test
    void retriesRateLimitAndServerErrorsWithBackoff() throws Exception {
        Script s = new Script().then(429).then(503).then(200);
        assertEquals(200, transport(s).get(URL, Map.of()).status());
        assertEquals(3, s.urls.size());
        assertEquals(List.of(1000L, 2000L), clock.sleeps);
    }

    @Test
    void givesUpAfterThreeTriesAndReturnsTheLastResponse() throws Exception {
        Script s = new Script().then(500).then(502).then(504);
        assertEquals(504, transport(s).get(URL, Map.of()).status());
        assertEquals(3, s.urls.size());
        assertEquals(2, clock.sleeps.size(), "no wait after the last try");
    }

    @Test
    void honoursRetryAfterSeconds() throws Exception {
        Script s = new Script().then(429, "7").then(200);
        assertEquals(200, transport(s).get(URL, Map.of()).status());
        assertEquals(List.of(7000L), clock.sleeps);
    }

    @Test
    void honoursRetryAfterHttpDate() throws Exception {
        // FakeClock wall time 1_700_000_000_000 is Tue, 14 Nov 2023 22:13:20 GMT.
        Script s = new Script().then(503, "Tue, 14 Nov 2023 22:13:25 GMT").then(200);
        assertEquals(200, transport(s).get(URL, Map.of()).status());
        assertEquals(List.of(5000L), clock.sleeps);
    }

    @Test
    void tooLongRetryAfterEndsTheRetries() throws Exception {
        Script s = new Script().then(429, "3600");
        assertEquals(429, transport(s).get(URL, Map.of()).status());
        assertEquals(1, s.urls.size());
        assertTrue(clock.sleeps.isEmpty());
    }

    @Test
    void answersAreNotRetried() throws Exception {
        for (int status : new int[] {400, 401, 403, 404}) {
            Script s = new Script().then(status);
            assertEquals(status, transport(s).get(URL, Map.of()).status());
            assertEquals(1, s.urls.size(), "HTTP " + status);
        }
        assertTrue(clock.sleeps.isEmpty());
    }

    @Test
    void retriesIoExceptionsThenRethrowsTheLast() {
        Script s = new Script()
            .thenThrow(new IOException("reset 1"))
            .thenThrow(new IOException("reset 2"))
            .thenThrow(new IOException("reset 3"));
        IOException e = assertThrows(IOException.class, () -> transport(s).get(URL, Map.of()));
        assertEquals("reset 3", e.getMessage());
        assertEquals(3, s.urls.size());
    }

    @Test
    void ioExceptionThenSuccessRecovers() throws Exception {
        Script s = new Script().thenThrow(new IOException("timeout")).then(200);
        assertEquals(200, transport(s).post(URL, "{}", Map.of()).status());
        assertEquals(List.of(1000L), clock.sleeps);
    }

    @Test
    void attemptsGoThroughTheRateLimiter() throws Exception {
        HostRateLimiter limiter = new HostRateLimiter(
            Map.of("api.tvmaze.com", new HostRateLimiter.Limit(1, 10_000L)), null, clock);
        Script s = new Script().then(503, "0").then(200);
        RetryingTransport t = new RetryingTransport(s, RetryPolicy.DEFAULT, limiter, clock);
        assertEquals(200, t.get(URL, Map.of()).status());
        // The retry waited for the host's next slot, not just Retry-After.
        assertEquals(List.of(10_000L), clock.sleeps);
    }

    @Test
    void retryAfterParsing() {
        RetryingTransport t = transport(new Script());
        assertNull(t.retryAfterMillis(null));
        assertNull(t.retryAfterMillis("soon"));
        assertNull(t.retryAfterMillis("-3"));
        assertEquals(0L, t.retryAfterMillis("0"));
        assertEquals(0L, t.retryAfterMillis("Mon, 13 Nov 2023 00:00:00 GMT"), "past date");
    }
}
