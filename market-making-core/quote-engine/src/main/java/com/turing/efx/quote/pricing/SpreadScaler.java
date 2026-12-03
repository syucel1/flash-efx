package com.turing.efx.quote.pricing;

import com.turing.efx.domain.PriceLadder;

/** bid = mid - (mid - bid) * k, ask = mid + (ask - mid) * k, per rung. */
public final class SpreadScaler implements LadderNode {

    private final double scale;

    public SpreadScaler(double scale) {
        if (scale < 1.0) {
            throw new IllegalArgumentException("spread scale below 1 would quote inside the core ladder");
        }
        this.scale = scale;
    }

    @Override
    public void apply(PriceLadder l) {
        for (int i = 0; i < l.rungCount; i++) {
            l.bids[i] = l.mid - (l.mid - l.bids[i]) * scale;
            l.asks[i] = l.mid + (l.asks[i] - l.mid) * scale;
        }
    }

    @Override
    public String name() {
        return "SpreadScaler";
    }
}
