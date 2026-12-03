package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;
import com.turing.efx.refdata.RefDataHolder;
import com.turing.efx.refdata.TradingSwitch;

/** Engine and pair must be in AUTO for an automatically priced deal. */
public final class PricingSwitchRule implements DealRule {

    private final RefDataHolder refData;

    public PricingSwitchRule(RefDataHolder refData) {
        this.refData = refData;
    }

    @Override
    public String check(VettingContext ctx, long now) {
        if (refData.get().engine().tradingSwitch() != TradingSwitch.AUTO) {
            return "ENGINE_NOT_AUTO";
        }
        if (ctx.pairConfig == null) {
            return "UNKNOWN_PAIR";
        }
        return ctx.pairConfig.tradingSwitch() == TradingSwitch.AUTO ? null : "PAIR_NOT_AUTO";
    }
}
