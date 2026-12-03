package com.flash.efx.quote.pricing;

import com.flash.efx.domain.PriceLadder;

/** Desk emergency pull: the ladder stays visible but cannot be dealt on. */
public final class PullOverlay implements LadderNode {

    private final boolean pulled;

    public PullOverlay(boolean pulled) {
        this.pulled = pulled;
    }

    @Override
    public void apply(PriceLadder l) {
        if (pulled) {
            l.indicative = true;
        }
    }

    @Override
    public String name() {
        return "PullOverlay";
    }
}
