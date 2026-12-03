package com.turing.efx.quote.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.domain.PriceLadder;
import com.turing.efx.refdata.BandConfig;
import com.turing.efx.refdata.ChannelConfig;
import com.turing.efx.refdata.PairConfig;
import com.turing.efx.refdata.TradingSwitch;
import java.util.List;
import org.junit.jupiter.api.Test;

class PricingGraphTest {

    static final PairConfig EURUSD = new PairConfig("EURUSD", 0.0001, 0.00001, TradingSwitch.AUTO,
            6, 5, 2_000, 1e9);

    static PriceLadder spot() {
        PriceLadder l = new PriceLadder();
        l.pair = "EURUSD";
        l.mid = 1.08500;
        l.addRung(1e6, 1.08498, 1.08502).addRung(2e6, 1.08497, 1.08503).addRung(5e6, 1.08495, 1.08505);
        return l;
    }

    @Test
    void ticksNeverNarrowTheSpread() {
        double[] out = new double[2];
        Ticks.align(1.084984, 1.085016, 0.00001, out);
        assertEquals(1.08498, out[0]);
        assertEquals(1.08502, out[1]);
        Ticks.align(1.085, 1.08502, 0.00001, out);
        assertEquals(1.085, out[0]);
        assertEquals(1.08502, out[1]);
    }

    @Test
    void bandGraphScalesSkewsAndRounds() {
        BandGraph g = new BandGraph(EURUSD, new BandConfig("direct", 1.5, 0, 0, 0, false));
        PriceLadder b = g.price(spot());
        // 0.2 pip half spread * 1.5 = 0.3 pip each side
        assertEquals(1.08497, b.bids[0]);
        assertEquals(1.08503, b.asks[0]);
        assertFalse(b.indicative);

        BandGraph skewed = new BandGraph(EURUSD, new BandConfig("s", 1.0, -0.1, -0.1, 0.1, false));
        PriceLadder s = skewed.price(spot());
        assertEquals(1.08496, s.bids[0]);
        assertEquals(1.08502, s.asks[0]);
    }

    @Test
    void pulledBandIsIndicative() {
        BandGraph g = new BandGraph(EURUSD, new BandConfig("p", 1.0, 0, 0, 0, true));
        assertTrue(g.price(spot()).indicative);
    }

    @Test
    void interpolatesBetweenRungs() {
        TwoWay tw = new TwoWay();
        DistributionGraph.interpolate(spot(), 1.5e6, tw);
        assertEquals(1.084975, tw.bid, 1e-9);
        assertEquals(1.085025, tw.ask, 1e-9);
        DistributionGraph.interpolate(spot(), 500_000, tw);
        assertEquals(1.08498, tw.bid, 1e-9);
        DistributionGraph.interpolate(spot(), 50e6, tw);
        assertTrue(tw.indicative);
        assertEquals("SIZE_NOT_AVAILABLE", tw.reason);
    }

    @Test
    void distributionCutsProfileAndGates() {
        ChannelConfig ch = new ChannelConfig("C", "fix", "direct", List.of(1e6, 5e6), 1000, 50);
        DistributionGraph d = new DistributionGraph(ch, EURUSD);
        TwoWay tw = d.price(spot(), 3e6, 1.085, 0, new TwoWay());
        // 2m rung is not in the profile so 3m interpolates between 1m and 5m, then rounds outwards
        assertEquals(1.08496, tw.bid);
        assertEquals(1.08504, tw.ask);
        assertFalse(tw.indicative);

        TwoWay stale = d.price(spot(), 1e6, 1.085, 3_000_000_000L, new TwoWay());
        assertTrue(stale.indicative);
        assertEquals("STALE", stale.reason);

        TwoWay off = d.price(spot(), 1e6, 1.0860, 0, new TwoWay());
        assertEquals("OFF_MID", off.reason);
    }

    @Test
    void gateCatchesWideAndCrossed() {
        SafetyGate gate = new SafetyGate(EURUSD);
        TwoWay wide = new TwoWay().set(1.0846, 1.0854, false, null);
        gate.check(wide, 1.085, 0);
        assertEquals("SPREAD_TOO_WIDE", wide.reason);
        TwoWay crossed = new TwoWay().set(1.0851, 1.0850, false, null);
        gate.check(crossed, 1.085, 0);
        assertEquals("CROSSED", crossed.reason);
    }
}
