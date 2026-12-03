package com.turing.efx.refdata;

/** A pricing band, see design doc 05 section 3. */
public record BandConfig(String name, double spreadScale, double skewBidPips, double skewAskPips,
                         double widenPips, boolean pulled) {
}
