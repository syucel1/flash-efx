package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;

/** Amount within the acceptance profile and not above the size that was quoted. */
public final class MaxDealSizeRule implements DealRule {

    @Override
    public String check(VettingContext ctx, long now) {
        if (!(ctx.amount > 0)) {
            return "BAD_AMOUNT";
        }
        if (ctx.amount > ctx.client.acceptance().maxDealSize()) {
            return "ABOVE_MAX_DEAL_SIZE";
        }
        return ctx.amount > ctx.hitQuote.amount + 1e-6 ? "ABOVE_QUOTED_AMOUNT" : null;
    }
}
