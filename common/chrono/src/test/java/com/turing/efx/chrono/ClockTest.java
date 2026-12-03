package com.turing.efx.chrono;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClockTest {

    @Test
    void systemClockIsCloseToWallClockAndMonotonic() {
        EpochClock c = EpochClock.system();
        long a = c.nanos();
        long b = c.nanos();
        assertTrue(b >= a);
        assertTrue(Math.abs(c.millis() - System.currentTimeMillis()) < 1_000);
    }

    @Test
    void manualClockMovesOnlyWhenTold() {
        ManualClock c = ManualClock.at("2026-12-03T10:00:00Z");
        long start = c.millis();
        c.advanceMillis(250);
        assertEquals(start + 250, c.millis());
    }
}
