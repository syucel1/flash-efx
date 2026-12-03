package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.deal.ledger.ThrottleLedger;

/** Deals per window per client, from the acceptance profile. */
public final class ClientThrottleRule implements DealRule {

    private final ThrottleLedger ledger;

    public ClientThrottleRule(ThrottleLedger ledger) {
        this.ledger = ledger;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        var a = ctx.client.acceptance();
        return ledger.tryRecord(ctx.account(), now, a.maxDeals(), a.throttleWindowMillis()) ? null : "CLIENT_THROTTLED";
    }
}
