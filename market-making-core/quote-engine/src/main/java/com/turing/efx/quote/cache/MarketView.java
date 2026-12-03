package com.turing.efx.quote.cache;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Latest spot mid per pair, written by the pricing loop, read by deal checks. */
public final class MarketView {

    public record Snapshot(double mid, long seq, long sourceNanos, boolean indicative) {
    }

    private final Map<String, Snapshot> latest = new ConcurrentHashMap<>();

    public void update(String pair, double mid, long seq, long sourceNanos, boolean indicative) {
        latest.put(pair, new Snapshot(mid, seq, sourceNanos, indicative));
    }

    public Snapshot get(String pair) {
        return latest.get(pair);
    }
}
