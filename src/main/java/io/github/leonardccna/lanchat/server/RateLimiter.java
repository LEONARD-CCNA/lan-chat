package io.github.leonardccna.lanchat.server;

import java.time.Clock;

/**
 * A token bucket: a client can send a short burst of messages, then about one message per refill interval. Stops one
 * person, or a stuck script, from flooding a room.
 */
public final class RateLimiter {
    private final int capacity;
    private final double perMilli;
    private final Clock clock;
    private double tokens;
    private long last;

    public RateLimiter(int capacity, double perSecond, Clock clock) {
        this.capacity = capacity;
        this.perMilli = perSecond / 1000.0;
        this.clock = clock;
        this.tokens = capacity;
        this.last = clock.millis();
    }

    public synchronized boolean tryAcquire() {
        long now = clock.millis();
        tokens = Math.min(capacity, tokens + (now - last) * perMilli);
        last = now;
        if (tokens >= 1) {
            tokens -= 1;
            return true;
        }
        return false;
    }
}
