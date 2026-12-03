package com.turing.efx.quote.pricing;

import com.turing.efx.domain.PriceLadder;
import com.turing.efx.refdata.BandConfig;
import com.turing.efx.refdata.PairConfig;
import java.util.List;

/**
 * Band graph for one pair and band (design doc 05 section 3). Thin slice has
 * the nodes that change a price; floor, balancer and decay come later.
 */
public final class BandGraph {

    private final String band;
    private final List<LadderNode> nodes;
    private final PriceLadder working = new PriceLadder();
    private long pricedSeq = -1;

    public BandGraph(PairConfig pair, BandConfig band) {
        this.band = band.name();
        this.nodes = List.of(
                new SpreadScaler(band.spreadScale()),
                new BandSkew(band.skewBidPips(), band.skewAskPips(), pair.pip()),
                new WideningOverlay(band.widenPips(), pair.pip()),
                new PullOverlay(band.pulled()),
                new TickAligner(pair.tick()));
    }

    /** @return the band ladder, valid until the next call */
    public PriceLadder price(PriceLadder spot) {
        working.copyFrom(spot);
        for (LadderNode n : nodes) {
            n.apply(working);
        }
        pricedSeq = spot.seq;
        return working;
    }

    /** Same as {@link #price} but reuses the result when this spot tick was already priced. */
    public PriceLadder priceOnce(PriceLadder spot) {
        return pricedSeq == spot.seq && spot.pair.equals(working.pair) ? working : price(spot);
    }

    public String band() {
        return band;
    }

    public List<String> nodeNames() {
        return nodes.stream().map(LadderNode::name).toList();
    }
}
