package com.turing.efx.quote.cache;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client price cache (design doc 07 section 4). One fixed ring per channel and
 * pair, the oldest quote is dropped when the ring wraps. Written only by the
 * pricing loop, read by the vetting lanes.
 */
public final class QuoteRingCache implements QuoteLookup {

    public static final int RING_SIZE = 1024;
    private static final int MASK = RING_SIZE - 1;

    private final Map<String, Ring> rings = new ConcurrentHashMap<>();
    private final Map<String, QuoteEntry> byKey = new ConcurrentHashMap<>();
    private final Map<String, QuoteEntry> latest = new ConcurrentHashMap<>();

    public void add(QuoteEntry q) {
        Ring ring = rings.computeIfAbsent(q.channel + "|" + q.pair, k -> new Ring());
        QuoteEntry dropped = ring.put(q);
        if (dropped != null) {
            byKey.remove(dropped.quoteKey, dropped);
        }
        byKey.put(q.quoteKey, q);
        latest.put(q.requestId, q);
    }

    @Override
    public QuoteEntry byKey(String quoteKey) {
        return quoteKey == null ? null : byKey.get(quoteKey);
    }

    @Override
    public QuoteEntry latestFor(String requestId) {
        return latest.get(requestId);
    }

    /** Stream ended: the request's quotes can no longer be dealt on. */
    public void endRequest(String requestId) {
        QuoteEntry last = latest.remove(requestId);
        if (last != null) {
            byKey.values().forEach(q -> {
                if (q.requestId.equals(requestId)) {
                    q.expire();
                }
            });
        }
    }

    public int size() {
        return byKey.size();
    }

    private static final class Ring {
        private final QuoteEntry[] slots = new QuoteEntry[RING_SIZE];
        private long cursor;

        QuoteEntry put(QuoteEntry q) {
            int idx = (int) (cursor++ & MASK);
            QuoteEntry old = slots[idx];
            slots[idx] = q;
            return old;
        }
    }
}
