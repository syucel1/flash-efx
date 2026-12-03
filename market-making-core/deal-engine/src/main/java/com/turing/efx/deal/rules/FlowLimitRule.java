package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.deal.ledger.FlowLedger;

/** Net flow per pair must stay inside the pair's flow limit after this deal. */
public final class FlowLimitRule implements DealRule {

    private final FlowLedger flow;

    public FlowLimitRule(FlowLedger flow) {
        this.flow = flow;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        double after = flow.net(ctx.pair) + ctx.signedBankBase();
        return Math.abs(after) <= ctx.pairConfig.flowLimit() ? null : "FLOW_LIMIT";
    }
}
