package com.turing.efx.quote.stream;

/**
 * Outbound circuit breaker: at most N quotes per second per subscription
 * (design doc 07 section 6). Fixed one second window, cheap and good enough.
 */
final class QuoteThrottle {

    private final int max;
    private long windowStart;
    private int sent;

    QuoteThrottle(int max) {
        this.max = max;
    }

    boolean tryAcquire(long nowNanos) {
        if (nowNanos - windowStart >= 1_000_000_000L) {
            windowStart = nowNanos;
            sent = 0;
        }
        if (sent >= max) {
            return false;
        }
        sent++;
        return true;
    }
}
