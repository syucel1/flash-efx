package com.turing.efx.quote.pricing;

import com.turing.efx.domain.PriceLadder;

/** Rounds every rung to the pair tick, in the bank's favour. */
public final class TickAligner implements LadderNode {

    private final double tick;
    private final double[] out = new double[2];

    public TickAligner(double tick) {
        this.tick = tick;
    }

    @Override
    public void apply(PriceLadder l) {
        for (int i = 0; i < l.rungCount; i++) {
            Ticks.align(l.bids[i], l.asks[i], tick, out);
            l.bids[i] = out[0];
            l.asks[i] = out[1];
        }
    }

    @Override
    public String name() {
        return "TickAligner";
    }
}
