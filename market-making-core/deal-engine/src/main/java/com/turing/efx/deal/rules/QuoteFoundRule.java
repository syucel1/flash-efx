package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.domain.OrderType;
import com.turing.efx.domain.Side;
import com.turing.efx.quote.cache.QuoteEntry;
import com.turing.efx.quote.cache.QuoteLookup;

/**
 * Finds the quote the order trades on and checks it is the client's own,
 * tradable, for the same pair and at the price the client sent. Thin slice
 * takes previously quoted orders only, limit and market come with RFQ.
 */
public final class QuoteFoundRule implements DealRule {

    private static final double PRICE_EPS = 1e-9;
    private final QuoteLookup quotes;

    public QuoteFoundRule(QuoteLookup quotes) {
        this.quotes = quotes;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        if (ctx.type != OrderType.PREVIOUSLY_QUOTED) {
            return "ORDER_TYPE_NOT_SUPPORTED";
        }
        QuoteEntry q = quotes.byKey(ctx.quoteKey);
        if (q == null) {
            return "UNKNOWN_QUOTE";
        }
        ctx.hitQuote = q;
        if (!q.session.equals(ctx.session)) {
            return "NOT_YOUR_QUOTE";
        }
        if (!q.pair.equals(ctx.pair)) {
            return "PAIR_MISMATCH";
        }
        if (q.indicative) {
            return "QUOTE_INDICATIVE";
        }
        double quoted = ctx.side == Side.BUY ? q.ask : q.bid;
        return Math.abs(quoted - ctx.price) < PRICE_EPS ? null : "PRICE_MISMATCH";
    }
}
