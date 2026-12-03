package com.turing.efx.deal.rules;

import com.turing.efx.deal.VettingContext;

/** One check in the vetting pipeline (design doc 08 section 5). */
public interface DealRule {

    /** @return null to pass, otherwise the reject reason sent to the client */
    String check(VettingContext ctx, long nowNanos);

    default String name() {
        return getClass().getSimpleName();
    }
}
