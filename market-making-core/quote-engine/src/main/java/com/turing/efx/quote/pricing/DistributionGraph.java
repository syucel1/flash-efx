package com.turing.efx.quote.pricing;

import com.turing.efx.domain.PriceLadder;
import com.turing.efx.refdata.ChannelConfig;
import com.turing.efx.refdata.PairConfig;
import java.util.List;

/**
 * Distribution graph for one channel and pair (design doc 05 section 4):
 * profile cut, amount interpolation, channel tick alignment, safety gate.
 */
public final class DistributionGraph {

    private final double[] profile;
    private final double tick;
    private final SafetyGate gate;
    private final PriceLadder cut = new PriceLadder();
    private final double[] aligned = new double[2];

    public DistributionGraph(ChannelConfig channel, PairConfig pair) {
        List<Double> rungs = channel.rungs();
        this.profile = new double[rungs.size()];
        for (int i = 0; i < profile.length; i++) {
            profile[i] = rungs.get(i);
        }
        this.tick = pair.tick();
        this.gate = new SafetyGate(pair);
    }

    /** ProfileCutter: keeps the band rungs this channel is priced at. */
    PriceLadder cut(PriceLadder band) {
        cut.copyFrom(band);
        cut.clearRungs();
        for (double size : profile) {
            for (int i = 0; i < band.rungCount; i++) {
                if (band.sizes[i] == size) {
                    cut.addRung(size, band.bids[i], band.asks[i]);
                    break;
                }
            }
        }
        return cut;
    }

    /** AmountInterpolator: linear between the rungs either side of the amount. */
    static void interpolate(PriceLadder l, double amount, TwoWay out) {
        if (l.rungCount == 0) {
            out.set(Double.NaN, Double.NaN, true, "NO_RUNGS");
            return;
        }
        if (amount <= l.sizes[0]) {
            out.set(l.bids[0], l.asks[0], l.indicative, l.indicative ? "BAND_INDICATIVE" : null);
            return;
        }
        for (int i = 1; i < l.rungCount; i++) {
            if (amount <= l.sizes[i]) {
                double w = (amount - l.sizes[i - 1]) / (l.sizes[i] - l.sizes[i - 1]);
                out.set(l.bids[i - 1] + w * (l.bids[i] - l.bids[i - 1]),
                        l.asks[i - 1] + w * (l.asks[i] - l.asks[i - 1]),
                        l.indicative, l.indicative ? "BAND_INDICATIVE" : null);
                return;
            }
        }
        int last = l.rungCount - 1;
        out.set(l.bids[last], l.asks[last], true, "SIZE_NOT_AVAILABLE");
    }

    /** Client price for one amount, through every node. */
    public TwoWay price(PriceLadder band, double amount, double midAnchor, long ladderAgeNanos, TwoWay out) {
        interpolate(cut(band), amount, out);
        if (!Double.isNaN(out.bid)) {
            Ticks.align(out.bid, out.ask, tick, aligned);
            out.bid = aligned[0];
            out.ask = aligned[1];
        }
        gate.check(out, midAnchor, ladderAgeNanos);
        return out;
    }

    public double largestRung() {
        return profile[profile.length - 1];
    }
}
