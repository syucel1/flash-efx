package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.domain.Side;
import com.turing.efx.quote.cache.QuoteEntry;
import com.turing.efx.quote.cache.QuoteLookup;

/**
 * Post hold price check (design doc 08 section 6): compares the dealt price
 * with what the client would be quoted now. Rejects only when the market moved
 * against the bank by more than the client's tolerance. Uses no information
 * from the order to change prices or trade.
 */
public final class LastLookRule implements DealRule {

    private final QuoteLookup quotes;

    public LastLookRule(QuoteLookup quotes) {
        this.quotes = quotes;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        QuoteEntry latest = quotes.latestFor(ctx.hitQuote.requestId);
        if (latest == null || latest.indicative) {
            return "NO_CURRENT_PRICE";
        }
        double tolerance = ctx.client.acceptance().lastLookTolerancePips() * ctx.pairConfig.pip();
        double movedAgainstUs = ctx.side == Side.BUY ? latest.ask - ctx.price : ctx.price - latest.bid;
        return movedAgainstUs > tolerance + 1e-12 ? "PRICE_MOVED" : null;
    }
}
