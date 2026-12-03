package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.quote.cache.MarketView;

/** Deal price within the client's tolerance of the current spot mid. */
public final class MidDistanceRule implements DealRule {

    private final MarketView market;

    public MidDistanceRule(MarketView market) {
        this.market = market;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        MarketView.Snapshot s = market.get(ctx.pair);
        if (s == null || s.indicative()) {
            return "NO_MARKET";
        }
        double pips = Math.abs(ctx.pairConfig.pips(ctx.price - s.mid()));
        return pips <= ctx.client.acceptance().midTolerancePips() + 1e-9 ? null : "OFF_MID";
    }
}
