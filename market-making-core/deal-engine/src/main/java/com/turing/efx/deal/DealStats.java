package com.turing.efx.deal;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Accept and reject counts, by reason. */
public final class DealStats {

    private final AtomicLong accepted = new AtomicLong();
    private final Map<String, AtomicLong> rejected = new ConcurrentHashMap<>();

    void recordAccept() {
        accepted.incrementAndGet();
    }

    void recordReject(String reason) {
        rejected.computeIfAbsent(reason, r -> new AtomicLong()).incrementAndGet();
    }

    public long acceptedCount() {
        return accepted.get();
    }

    public long rejectedCount() {
        return rejected.values().stream().mapToLong(AtomicLong::get).sum();
    }

    public long rejected(String reason) {
        AtomicLong n = rejected.get(reason);
        return n == null ? 0 : n.get();
    }

    @Override
    public String toString() {
        Map<String, Long> r = new TreeMap<>();
        rejected.forEach((k, v) -> r.put(k, v.get()));
        return "accepted=" + accepted.get() + " rejected=" + r;
    }
}
