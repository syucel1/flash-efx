package com.turing.efx.chrono;

import java.time.Instant;

/** Clock moved by hand, for tests and replays. */
public final class ManualClock implements EpochClock {

    private volatile long nanos;

    public ManualClock(long epochNanos) {
        this.nanos = epochNanos;
    }

    public static ManualClock at(String isoInstant) {
        Instant i = Instant.parse(isoInstant);
        return new ManualClock(i.getEpochSecond() * 1_000_000_000L + i.getNano());
    }

    @Override
    public long nanos() {
        return nanos;
    }

    public ManualClock advanceMillis(long ms) {
        nanos += ms * 1_000_000L;
        return this;
    }

    public ManualClock set(long epochNanos) {
        nanos = epochNanos;
        return this;
    }
}
