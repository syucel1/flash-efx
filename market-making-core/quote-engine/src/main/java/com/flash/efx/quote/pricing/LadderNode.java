package com.flash.efx.quote.pricing;

import com.flash.efx.domain.PriceLadder;

/** One step of the band graph. Reads and writes the working ladder in place. */
public interface LadderNode {

    void apply(PriceLadder ladder);

    String name();
}
