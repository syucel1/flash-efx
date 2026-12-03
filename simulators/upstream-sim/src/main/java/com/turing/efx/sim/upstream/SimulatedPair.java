package com.turing.efx.sim.upstream;

import java.util.List;

/**
 * How one pair is simulated.
 *
 * @param startMid       first mid
 * @param pip            pip size
 * @param volPipsPerTick standard deviation of the mid move per tick, in pips
 * @param rungs          rung sizes
 * @param halfSpreadPips half spread per rung, same length as rungs
 */
public record SimulatedPair(String pair, double startMid, double pip, double volPipsPerTick,
                            List<Double> rungs, List<Double> halfSpreadPips) {

    public SimulatedPair {
        if (rungs.size() != halfSpreadPips.size()) {
            throw new IllegalArgumentException("rungs and spreads differ in length");
        }
        rungs = List.copyOf(rungs);
        halfSpreadPips = List.copyOf(halfSpreadPips);
    }

    public static SimulatedPair eurusd() {
        return new SimulatedPair("EURUSD", 1.08500, 0.0001, 0.15,
                List.of(1e6, 2e6, 5e6, 10e6, 25e6),
                List.of(0.2, 0.3, 0.5, 0.8, 1.5));
    }
}
