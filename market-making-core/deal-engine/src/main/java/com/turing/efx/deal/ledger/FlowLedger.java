package com.turing.efx.deal.ledger;

import java.util.HashMap;
import java.util.Map;

/** Bank's net base position per pair from accepted client deals. */
public final class FlowLedger {

    private final Map<String, Double> net = new HashMap<>();

    public synchronized double net(String pair) {
        return net.getOrDefault(pair, 0.0);
    }

    public synchronized void apply(String pair, double signedBase) {
        net.merge(pair, signedBase, Double::sum);
    }
}
