package com.turing.efx.chrono;

/**
 * Epoch nanos built from one wall clock reading at start plus System.nanoTime,
 * so it is monotonic and cheap. Drift against NTP is fine for a single run.
 */
public final class SystemEpochClock implements EpochClock {

    static final SystemEpochClock INSTANCE = new SystemEpochClock();

    private final long baseEpochNanos;
    private final long baseNanoTime;

    private SystemEpochClock() {
        this.baseEpochNanos = System.currentTimeMillis() * 1_000_000L;
        this.baseNanoTime = System.nanoTime();
    }

    @Override
    public long nanos() {
        return baseEpochNanos + (System.nanoTime() - baseNanoTime);
    }
}
