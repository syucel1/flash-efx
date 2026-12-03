package com.turing.efx.quote.pricing;

import com.turing.efx.domain.PriceLadder;

/** Desk skew for the band, in pips per side. Hedge skew is already inside the spot ladder. */
public final class BandSkew implements LadderNode {

    private final double bidShift;
    private final double askShift;

    public BandSkew(double bidPips, double askPips, double pip) {
        this.bidShift = bidPips * pip;
        this.askShift = askPips * pip;
    }

    @Override
    public void apply(PriceLadder l) {
        if (bidShift == 0 && askShift == 0) {
            return;
        }
        for (int i = 0; i < l.rungCount; i++) {
            l.bids[i] += bidShift;
            l.asks[i] += askShift;
        }
    }

    @Override
    public String name() {
        return "BandSkew";
    }
}
