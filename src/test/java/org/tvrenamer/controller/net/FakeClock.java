package org.tvrenamer.controller.net;

import java.util.ArrayList;
import java.util.List;

/** Test clock: sleeping just advances time and records the wait. */
final class FakeClock implements HttpClock {
    long now = 1_000_000L;
    long wall = 1_700_000_000_000L;
    final List<Long> sleeps = new ArrayList<>();

    @Override
    public synchronized long nowMillis() {
        return now;
    }

    @Override
    public long wallMillis() {
        return wall;
    }

    @Override
    public synchronized void sleep(long millis) {
        if (millis > 0) {
            sleeps.add(millis);
            now += millis;
            wall += millis;
        }
    }
}
