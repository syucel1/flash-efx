package com.turing.efx.deal.ledger;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Sliding window deal count per account. */
public final class ThrottleLedger {

    private final Map<String, ArrayDeque<Long>> recent = new HashMap<>();

    public synchronized boolean tryRecord(String account, long nowNanos, int max, long windowMillis) {
        ArrayDeque<Long> q = recent.computeIfAbsent(account, a -> new ArrayDeque<>());
        long cutoff = nowNanos - windowMillis * 1_000_000L;
        while (!q.isEmpty() && q.peekFirst() <= cutoff) {
            q.pollFirst();
        }
        if (q.size() >= max) {
            return false;
        }
        q.addLast(nowNanos);
        return true;
    }
}
