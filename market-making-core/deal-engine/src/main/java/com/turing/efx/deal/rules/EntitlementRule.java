package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;

/** Client is known, enabled for streaming and for the pair. */
public final class EntitlementRule implements DealRule {

    @Override
    public String check(VettingContext ctx, long now) {
        if (ctx.client == null) {
            return "UNKNOWN_SESSION";
        }
        if (!ctx.client.streaming()) {
            return "NOT_ENABLED_FOR_STREAMING";
        }
        return ctx.client.enabledFor(ctx.pair) ? null : "PAIR_NOT_ENABLED";
    }
}
