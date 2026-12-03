package com.turing.efx.sim.upstream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.chrono.ManualClock;
import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.PriceLadder;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LadderSimulatorTest {

    private static List<PriceLadder> run(long seed) {
        InMemoryConduit c = new InMemoryConduit();
        ManualClock clock = ManualClock.at("2026-12-03T10:00:00Z");
        LadderSimulator sim = new LadderSimulator(c.publisher(Channels.SPOT_LADDER), clock,
                List.of(SimulatedPair.eurusd()), 100, seed);
        for (int i = 0; i < 20; i++) {
            sim.doWork();
            clock.advanceMillis(100);
        }
        List<PriceLadder> out = new ArrayList<>();
        c.subscriber(Channels.SPOT_LADDER, "t").poll((l, p) -> out.add(new PriceLadder().copyFrom(l)), 100);
        return out;
    }

    @Test
    void publishesOneSaneLadderPerInterval() {
        List<PriceLadder> ladders = run(42);
        assertEquals(20, ladders.size());
        for (PriceLadder l : ladders) {
            assertEquals(5, l.rungCount);
            for (int r = 0; r < l.rungCount; r++) {
                assertTrue(l.bids[r] < l.mid && l.mid < l.asks[r], l.toString());
                if (r > 0) {
                    assertTrue(l.bids[r] <= l.bids[r - 1], "bids get worse with size");
                    assertTrue(l.asks[r] >= l.asks[r - 1], "asks get worse with size");
                }
            }
        }
    }

    @Test
    void sameSeedSameLadders() {
        assertEquals(run(7), run(7));
    }
}
