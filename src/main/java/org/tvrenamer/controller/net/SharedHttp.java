package org.tvrenamer.controller.net;

import java.util.Map;
import org.tvrenamer.controller.tvdb.JdkHttpTransport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;

/**
 * The one HTTP transport the provider clients share, so the per-host rate
 * limit holds across all of them (show searches and listings run on separate
 * thread pools against the same host) and one JDK HttpClient is reused.
 */
public final class SharedHttp {

    /** TVMaze documents a limit of about 20 calls per 10 seconds per IP. */
    static final HostRateLimiter.Limit TVMAZE_LIMIT =
        new HostRateLimiter.Limit(20, 10_000L);

    /** Other hosts publish higher limits (or none); stay polite anyway. */
    static final HostRateLimiter.Limit DEFAULT_LIMIT =
        new HostRateLimiter.Limit(20, 1_000L);

    private static final TvdbV4Transport TRANSPORT = new RetryingTransport(
        new JdkHttpTransport(),
        RetryPolicy.DEFAULT,
        new HostRateLimiter(Map.of("api.tvmaze.com", TVMAZE_LIMIT), DEFAULT_LIMIT,
            HttpClock.SYSTEM),
        HttpClock.SYSTEM);

    private SharedHttp() {}

    /** @return the shared, rate-limited, retrying transport */
    public static TvdbV4Transport transport() {
        return TRANSPORT;
    }
}
