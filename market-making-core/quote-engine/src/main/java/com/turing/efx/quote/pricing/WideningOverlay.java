package com.turing.efx.quote.pricing;

import com.turing.efx.domain.PriceLadder;

/** Extra spread on each side, in pips. */
public final class WideningOverlay implements LadderNode {

    private final double widen;

    public WideningOverlay(double widenPips, double pip) {
        this.widen = widenPips * pip;
    }

    @Override
    public void apply(PriceLadder l) {
        if (widen == 0) {
            return;
        }
        for (int i = 0; i < l.rungCount; i++) {
            l.bids[i] -= widen;
            l.asks[i] += widen;
        }
    }

    @Override
    public String name() {
        return "WideningOverlay";
    }
}
