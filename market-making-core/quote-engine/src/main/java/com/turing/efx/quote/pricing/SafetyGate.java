package com.turing.efx.quote.pricing;

import com.turing.efx.refdata.PairConfig;

/**
 * Last check before a price can leave: not crossed, spread within limit,
 * close to the spot mid, ladder not stale. A failure makes the price
 * indicative and says why. No client price skips this.
 */
public final class SafetyGate {

    private final PairConfig pair;

    public SafetyGate(PairConfig pair) {
        this.pair = pair;
    }

    public void check(TwoWay p, double midAnchor, long ladderAgeNanos) {
        if (p.indicative) {
            return;
        }
        if (!(p.bid < p.ask)) {
            p.indicative = true;
            p.reason = "CROSSED";
        } else if (pair.pips(p.ask - p.bid) > pair.maxSpreadPips() + 1e-9) {
            p.indicative = true;
            p.reason = "SPREAD_TOO_WIDE";
        } else if (Math.abs(pair.pips(p.mid() - midAnchor)) > pair.maxMidDeviationPips() + 1e-9) {
            p.indicative = true;
            p.reason = "OFF_MID";
        } else if (ladderAgeNanos > pair.maxLadderAgeMillis() * 1_000_000L) {
            p.indicative = true;
            p.reason = "STALE";
        }
    }
}
