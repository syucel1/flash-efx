package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.deal.ledger.CreditLedger;

/** Reserves the deal's USD notional against the client's credit line. Released on reject. */
public final class CreditCheckRule implements DealRule {

    private final CreditLedger credit;

    public CreditCheckRule(CreditLedger credit) {
        this.credit = credit;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        ctx.usdNotional = CreditLedger.usdNotional(ctx.pair, ctx.amount, ctx.price);
        if (!credit.reserve(ctx.account(), ctx.usdNotional, ctx.client.creditLineUsd())) {
            return "CREDIT_LIMIT";
        }
        ctx.creditReserved = true;
        return null;
    }
}
