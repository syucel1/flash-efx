package com.turing.efx.chrono;

/** Wall clock time. Inject this, never call System.currentTimeMillis in business code. */
public interface EpochClock {

    long nanos();

    default long millis() {
        return nanos() / 1_000_000L;
    }

    static EpochClock system() {
        return SystemEpochClock.INSTANCE;
    }
}
