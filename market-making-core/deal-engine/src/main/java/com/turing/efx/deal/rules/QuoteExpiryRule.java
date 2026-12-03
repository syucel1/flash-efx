package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;

/** The hit quote must still be live when the order arrives. */
public final class QuoteExpiryRule implements DealRule {

    @Override
    public String check(VettingContext ctx, long now) {
        return ctx.hitQuote.expired(ctx.receivedNanos > 0 ? ctx.receivedNanos : now) ? "QUOTE_EXPIRED" : null;
    }
}
