package org.tvrenamer.controller.net;

/**
 * Time source and sleeper for {@link RetryingTransport} and
 * {@link HostRateLimiter}, so tests can run the retry and rate-limit policy
 * on a fake clock without sleeping.
 */
public interface HttpClock {

    /** @return a monotonic time in milliseconds (only differences matter) */
    long nowMillis();

    /** @return wall-clock time in epoch milliseconds, for HTTP dates */
    long wallMillis();

    /**
     * Wait for the given time.
     *
     * @param millis how long to wait; zero or less returns at once
     * @throws InterruptedException if interrupted while waiting
     */
    void sleep(long millis) throws InterruptedException;

    /** The real clock. */
    HttpClock SYSTEM = new HttpClock() {
        @Override
        public long nowMillis() {
            return System.nanoTime() / 1_000_000L;
        }

        @Override
        public long wallMillis() {
            return System.currentTimeMillis();
        }

        @Override
        public void sleep(long millis) throws InterruptedException {
            if (millis > 0) {
                Thread.sleep(millis);
            }
        }
    };
}
