package com.turing.efx.quote.pricing;

/** Price for one amount out of the distribution graph. Mutable, reused per call. */
public final class TwoWay {

    public double bid;
    public double ask;
    public boolean indicative;
    public String reason;

    public TwoWay set(double bid, double ask, boolean indicative, String reason) {
        this.bid = bid;
        this.ask = ask;
        this.indicative = indicative;
        this.reason = reason;
        return this;
    }

    public double mid() {
        return (bid + ask) / 2;
    }

    @Override
    public String toString() {
        return bid + "/" + ask + (indicative ? " IND(" + reason + ")" : "");
    }
}
